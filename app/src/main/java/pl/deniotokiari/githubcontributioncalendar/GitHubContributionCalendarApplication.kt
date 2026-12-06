package pl.deniotokiari.githubcontributioncalendar

import android.app.Application
import com.google.firebase.Firebase
import com.google.firebase.analytics.analytics
import com.google.firebase.crashlytics.crashlytics
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.workmanager.koin.workManagerFactory
import org.koin.core.context.startKoin

class GitHubContributionCalendarApplication : Application() {
    override fun onCreate() {
        super.onCreate()

        setFirebaseCollectionEnabled(!BuildConfig.DEBUG)

        startKoin {
            androidContext(this@GitHubContributionCalendarApplication)
            workManagerFactory()

            modules(appModules)
        }
    }
}

/** Turns Crashlytics and Analytics collection on or off (local flags only, no network). */
fun setFirebaseCollectionEnabled(enabled: Boolean) {
    Firebase.crashlytics.isCrashlyticsCollectionEnabled = enabled
    Firebase.analytics.setAnalyticsCollectionEnabled(enabled)
}
