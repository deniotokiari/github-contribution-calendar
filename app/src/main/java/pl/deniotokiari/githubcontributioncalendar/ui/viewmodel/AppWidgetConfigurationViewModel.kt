package pl.deniotokiari.githubcontributioncalendar.ui.viewmodel

import android.os.PowerManager
import androidx.lifecycle.ViewModel
import androidx.work.WorkManager
import kotlinx.coroutines.launch
import pl.deniotokiari.githubcontributioncalendar.PackageName
import pl.deniotokiari.githubcontributioncalendar.analytics.AppAnalytics
import pl.deniotokiari.githubcontributioncalendar.core.ApplicationScope
import pl.deniotokiari.githubcontributioncalendar.core.flatMap
import pl.deniotokiari.githubcontributioncalendar.core.mapSuccess
import pl.deniotokiari.githubcontributioncalendar.core.successOrNull
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetId
import pl.deniotokiari.githubcontributioncalendar.data.repository.AppConfigurationRepository
import pl.deniotokiari.githubcontributioncalendar.data.repository.WidgetRepository
import pl.deniotokiari.githubcontributioncalendar.domain.model.WidgetIdentifiers
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.SetUpWidgetUseCase
import pl.deniotokiari.githubcontributioncalendar.work.UpdateAppWidgetWorker

class AppWidgetConfigurationViewModel(
    private val powerManager: PowerManager?,
    private val packageName: PackageName,
    private val appAnalytics: AppAnalytics,
    private val workManager: WorkManager,
    private val appConfigurationRepository: AppConfigurationRepository,
    private val setUpWidgetUseCase: SetUpWidgetUseCase,
    private val applicationScope: ApplicationScope,
    private val widgetRepository: WidgetRepository,
) : ViewModel() {
    fun isIgnoringBatteryOptimizations(): Boolean =
        powerManager?.isIgnoringBatteryOptimizations(packageName.value) == true

    /** The user a placed widget is set up for (reconfigure flow); empty for a new widget. */
    suspend fun currentUserName(widgetId: Int): String =
        widgetRepository
            .getGlanceId(WidgetId(widgetId))
            .flatMap { widgetRepository.getUserName(it) }
            .successOrNull()
            ?.value
            .orEmpty()

    // The configuration activity finishes right after this call, so the work runs in the app scope.
    fun setUpWidget(
        widgetId: Int,
        userName: String,
    ) {
        applicationScope.launch {
            setUpWidgetUseCase(
                WidgetIdentifiers(
                    widgetId = WidgetId(widgetId),
                    userName = UserName(userName),
                ),
            )

            appConfigurationRepository.getUpdateInterval().mapSuccess {
                UpdateAppWidgetWorker.start(workManager, it)
            }

            appAnalytics.trackWidgetAdd(userName)
        }
    }

    fun trackIsIgnoringBatteryOptimizations() {
        appAnalytics.trackIsIgnoringBatteryOptimizations(isIgnoringBatteryOptimizations())
    }
}
