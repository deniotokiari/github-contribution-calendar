package pl.deniotokiari.githubcontributioncalendar.testutil

import android.content.Context
import androidx.glance.appwidget.AppWidgetId
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import pl.deniotokiari.githubcontributioncalendar.data.datasource.GitHubLocalDataSource
import pl.deniotokiari.githubcontributioncalendar.data.datasource.GlanceIdProvider
import pl.deniotokiari.githubcontributioncalendar.data.model.Contributions
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetId
import pl.deniotokiari.githubcontributioncalendar.data.repository.WidgetRepository
import pl.deniotokiari.githubcontributioncalendar.ui.widget.AppWidget

object TestWidgets {
    const val WITH_DATA = 1001
    const val EMPTY = 1002
    const val FAILING = 1003
    const val UNCONFIGURED = 1004
    const val LOADING = 1005
}

/** Writes widget state straight into the app stores, bypassing the network fakes. */
class ScenarioSeeder(
    private val context: Context,
) : KoinComponent {
    /**
     * [contributions] null stores nothing (the widget fails to load); an empty list gives the Empty state.
     */
    suspend fun widget(
        userName: String,
        widgetId: Int,
        contributions: Contributions?,
        configured: Boolean = true,
        identity: Boolean = true,
    ) {
        if (identity) {
            updateAppWidgetState(context, PreferencesGlanceStateDefinition, AppWidgetId(widgetId)) {
                it.toMutablePreferences().apply {
                    this[AppWidget.USER_NAME_KEY] = userName
                    this[AppWidget.WIDGET_ID_KEY] = widgetId
                }
            }
            (get<GlanceIdProvider>() as FakeGlanceIdProvider).place(widgetId)
        }

        if (configured) {
            get<WidgetRepository>().addConfiguration(
                UserName(userName),
                WidgetId(widgetId),
                WidgetConfiguration.default(),
            )
        }

        if (contributions != null) {
            get<GitHubLocalDataSource>().addContributions(UserName(userName), contributions)
        }
    }
}
