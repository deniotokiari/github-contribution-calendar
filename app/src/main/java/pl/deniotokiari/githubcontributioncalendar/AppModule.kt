package pl.deniotokiari.githubcontributioncalendar

import android.content.Context
import android.os.PowerManager
import android.util.Log
import androidx.core.content.getSystemService
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.work.WorkManager
import com.google.firebase.Firebase
import com.google.firebase.analytics.analytics
import com.google.firebase.crashlytics.crashlytics
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.core.module.Module
import org.koin.core.module.dsl.singleOf
import org.koin.core.qualifier.named
import org.koin.dsl.bind
import org.koin.dsl.module
import pl.deniotokiari.githubcontributioncalendar.analytics.Analytics
import pl.deniotokiari.githubcontributioncalendar.analytics.AppAnalytics
import pl.deniotokiari.githubcontributioncalendar.analytics.FirebaseAnalyticsImpl
import pl.deniotokiari.githubcontributioncalendar.core.AppDispatchers
import pl.deniotokiari.githubcontributioncalendar.core.ApplicationScope
import pl.deniotokiari.githubcontributioncalendar.core.misc.Logger
import pl.deniotokiari.githubcontributioncalendar.data.dataModule
import pl.deniotokiari.githubcontributioncalendar.data.datasource.AppConfigurationRemoteDataSource
import pl.deniotokiari.githubcontributioncalendar.domain.domainModule
import pl.deniotokiari.githubcontributioncalendar.network.GitHubService
import pl.deniotokiari.githubcontributioncalendar.network.createApolloClient
import pl.deniotokiari.githubcontributioncalendar.ui.uiModule
import pl.deniotokiari.githubcontributioncalendar.ui.widget.AppWidget
import pl.deniotokiari.githubcontributioncalendar.work.workModule

// Koin qualifiers and DataStore file names (persisted on devices: never change the values)
const val CONTRIBUTION_STORE = "contribution"
const val WIDGET_CONFIGURATION_STORE = "widgetConfiguration"

private const val LOG_TAG = "commitgrid"

@JvmInline
value class PackageName(
    val value: String,
)

val appModule =
    module {
        single {
            val appConfiguration = get<AppConfigurationRemoteDataSource>()
            createApolloClient(
                tokenProvider = appConfiguration::getGitHubToken,
                urlProvider = appConfiguration::getGitHubUrl,
            )
        }
        single { Firebase.analytics }
        single { FirebaseRemoteConfig.getInstance() }
        singleOf(::FirebaseAnalyticsImpl) bind Analytics::class
        singleOf(::AppAnalytics)
        singleOf(::GitHubService)
        single(named(CONTRIBUTION_STORE)) { get<Context>().contributionsDataStore }
        single(named(WIDGET_CONFIGURATION_STORE)) { get<Context>().widgetConfigurationDataStore }
        single { GlanceAppWidgetManager(get()) }
        factory { AppWidget() }
        single { WorkManager.getInstance(get()) }
        single { PackageName(get<Context>().packageName) }
        single<PowerManager?> { get<Context>().getSystemService<PowerManager>() }
        single { AppDispatchers() }
        single { ApplicationScope(CoroutineScope(SupervisorJob() + Dispatchers.Default)) }

        single<Logger> {
            if (BuildConfig.DEBUG) {
                LogLogger()
            } else {
                FirebaseLogger()
            }
        }
    }

val appModules: List<Module> = listOf(appModule, dataModule, domainModule, workModule, uiModule)

// for user contributions
private val Context.contributionsDataStore: DataStore<Preferences> by preferencesDataStore(name = CONTRIBUTION_STORE)

// for widget configuration
private val Context.widgetConfigurationDataStore: DataStore<Preferences> by preferencesDataStore(
    name = WIDGET_CONFIGURATION_STORE,
)

private class FirebaseLogger : Logger {
    override fun message(message: String) {
        Firebase.crashlytics.log(message)
    }

    override fun error(error: Throwable) {
        Firebase.crashlytics.recordException(error)
    }
}

private class LogLogger : Logger {
    override fun message(message: String) {
        Log.d(LOG_TAG, message)
    }

    override fun error(error: Throwable) {
        Log.e(LOG_TAG, error.message, error)
    }
}
