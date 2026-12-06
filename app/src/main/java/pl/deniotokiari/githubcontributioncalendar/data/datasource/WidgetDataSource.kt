package pl.deniotokiari.githubcontributioncalendar.data.datasource

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import pl.deniotokiari.githubcontributioncalendar.core.Result
import pl.deniotokiari.githubcontributioncalendar.core.catchingData
import pl.deniotokiari.githubcontributioncalendar.core.mapSuccess
import pl.deniotokiari.githubcontributioncalendar.data.model.Contributions
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetId
import pl.deniotokiari.githubcontributioncalendar.ui.widget.AppWidget

class WidgetDataSource(
    private val context: Context,
    private val glanceIdProvider: GlanceIdProvider,
    private val widget: AppWidget
) {
    suspend fun getGlanceId(widgetId: WidgetId): Result<GlanceId, DataError> = catchingData {
        glanceIdProvider.getGlanceIds().forEach { id ->
            val preferences = widget.getAppWidgetState<Preferences>(context, id)

            if (preferences[AppWidget.WIDGET_ID_KEY] == widgetId.value) {
                return@catchingData id
            }
        }

        glanceIdProvider.getGlanceIdBy(widgetId.value)
    }

    suspend fun setWidgetData(
        glanceId: GlanceId,
        userName: UserName,
        widgetId: WidgetId,
        widgetConfiguration: WidgetConfiguration,
        contributions: Contributions? = null
    ): Result<Unit, DataError> = catchingData {
        updateAppWidgetState(context, glanceId) {
            it[AppWidget.USER_NAME_KEY] = userName.value
            it[AppWidget.WIDGET_ID_KEY] = widgetId.value
            it[AppWidget.CONFIG_KEY] = widgetConfiguration.toLocalModel()
            contributions?.let { c -> it[AppWidget.COLORS_KEY] = c.toLocalModel() }
        }
    }.mapSuccess { }

    suspend fun updateAllWidgets(): Result<Unit, DataError> = catchingData {
        widget.updateAll(context)
    }.mapSuccess { }

    suspend fun updateWidget(glanceId: GlanceId): Result<Unit, DataError> = catchingData {
        widget.update(context, glanceId)
    }.mapSuccess { }

    suspend fun getAllGlanceIds(): Result<List<GlanceId>, DataError> = catchingData {
        glanceIdProvider.getGlanceIds()
    }

    suspend fun getAllAppWidgetIds(): Result<List<WidgetId>, DataError> = catchingData {
        glanceIdProvider.getGlanceIds().map { WidgetId(glanceIdProvider.getAppWidgetId(it)) }
    }

    suspend fun getUserName(glanceId: GlanceId): Result<UserName, DataError> = catchingData {
        val preferences = widget.getAppWidgetState<Preferences>(context, glanceId)
        val userName = preferences[AppWidget.USER_NAME_KEY]

        userName ?: throw Exception("Null user name for $glanceId")
    }.mapSuccess { UserName(it) }

    suspend fun updateContributions(glanceId: GlanceId, contributions: Contributions): Result<Unit, DataError> =
        catchingData {
            updateAppWidgetState(context, glanceId) { prefs ->
                prefs[AppWidget.COLORS_KEY] = contributions.toLocalModel()
            }
        }.mapSuccess { }

    suspend fun updateConfiguration(glanceId: GlanceId, configuration: WidgetConfiguration): Result<Unit, DataError> =
        catchingData {
            updateAppWidgetState(context, glanceId) { prefs ->
                prefs[AppWidget.CONFIG_KEY] = configuration.toLocalModel()
            }
        }.mapSuccess { }
}