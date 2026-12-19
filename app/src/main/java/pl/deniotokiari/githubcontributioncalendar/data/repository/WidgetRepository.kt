package pl.deniotokiari.githubcontributioncalendar.data.repository

import androidx.glance.GlanceId
import kotlinx.coroutines.flow.Flow
import pl.deniotokiari.githubcontributioncalendar.core.Result
import pl.deniotokiari.githubcontributioncalendar.data.datasource.WidgetConfigurationDataStore
import pl.deniotokiari.githubcontributioncalendar.data.datasource.WidgetDataSource
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError
import pl.deniotokiari.githubcontributioncalendar.data.model.StoredWidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetId

/**
 * Everything the domain needs to know about widgets: which ones are placed (Glance state, identity only),
 * their configuration (app DataStore, the single source of truth) and the render triggers.
 */
class WidgetRepository(
    private val widgetDataSource: WidgetDataSource,
    private val configurationDataStore: WidgetConfigurationDataStore,
) {
    suspend fun getGlanceId(widgetId: WidgetId): Result<GlanceId, DataError> = widgetDataSource.getGlanceId(widgetId)

    suspend fun getAllGlanceIds(): Result<List<GlanceId>, DataError> = widgetDataSource.getAllGlanceIds()

    suspend fun getAllAppWidgetIds(): Result<List<WidgetId>, DataError> = widgetDataSource.getAllAppWidgetIds()

    fun getAppWidgetId(glanceId: GlanceId): Result<WidgetId, DataError> = widgetDataSource.getAppWidgetId(glanceId)

    suspend fun getUserName(glanceId: GlanceId): Result<UserName, DataError> = widgetDataSource.getUserName(glanceId)

    suspend fun setWidgetIdentity(
        glanceId: GlanceId,
        userName: UserName,
        widgetId: WidgetId,
    ): Result<Unit, DataError> = widgetDataSource.setWidgetIdentity(glanceId, userName, widgetId)

    suspend fun updateWidget(glanceId: GlanceId): Result<Unit, DataError> = widgetDataSource.updateWidget(glanceId)

    suspend fun updateAllWidgets(): Result<Unit, DataError> = widgetDataSource.updateAllWidgets()

    fun allConfigurations(): Flow<Result<List<StoredWidgetConfiguration>, DataError>> =
        configurationDataStore.allConfigurations()

    fun configuration(
        userName: UserName,
        widgetId: WidgetId,
    ): Flow<Result<WidgetConfiguration, DataError>> = configurationDataStore.configuration(userName, widgetId)

    suspend fun addConfiguration(
        userName: UserName,
        widgetId: WidgetId,
        configuration: WidgetConfiguration,
    ): Result<Unit, DataError> = configurationDataStore.addConfiguration(userName, widgetId, configuration)

    suspend fun removeConfiguration(
        userName: UserName,
        widgetId: WidgetId,
    ): Result<Unit, DataError> = configurationDataStore.removeConfiguration(userName, widgetId)

    fun defaultConfiguration(): WidgetConfiguration = configurationDataStore.defaultConfiguration()
}
