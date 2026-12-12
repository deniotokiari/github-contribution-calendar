package pl.deniotokiari.githubcontributioncalendar.data.datasource

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import pl.deniotokiari.githubcontributioncalendar.core.Result
import pl.deniotokiari.githubcontributioncalendar.core.catchingData
import pl.deniotokiari.githubcontributioncalendar.core.mapSuccess
import pl.deniotokiari.githubcontributioncalendar.core.misc.Logger
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError
import pl.deniotokiari.githubcontributioncalendar.data.model.StoredWidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetId

private const val KEY_DELIMITER = ":"

class WidgetConfigurationDataStore(
    private val dataStore: DataStore<Preferences>,
    private val logger: Logger,
) {
    fun allConfigurations(): Flow<Result<List<StoredWidgetConfiguration>, DataError>> =
        dataStore.data.map {
            catchingData {
                // Parse entry by entry: one malformed entry must not hide the valid ones.
                it.asMap().mapNotNull { (key, value) ->
                    try {
                        val userName = key.name.substringBefore(KEY_DELIMITER)
                        val widgetId = key.name.substringAfter(KEY_DELIMITER)

                        if (widgetId.toIntOrNull() == null) {
                            throw Exception("Invalid widget id: $widgetId, key: ${key.name}, value: $value")
                        }

                        val configuration =
                            WidgetConfiguration.fromLocalModel(value as? String)
                                ?: throw Exception("Invalid configuration, key: ${key.name}, value: $value")

                        StoredWidgetConfiguration(UserName(userName), WidgetId(widgetId.toInt()), configuration)
                    } catch (e: Exception) {
                        logger.error(e)
                        null
                    }
                }
            }
        }

    fun configuration(
        userName: UserName,
        widgetId: WidgetId,
    ): Flow<Result<WidgetConfiguration, DataError>> =
        dataStore.data
            .map { it[configurationKey(userName, widgetId)] }
            .distinctUntilChanged()
            .map { stored ->
                catchingData {
                    WidgetConfiguration.fromLocalModel(stored)
                        ?: throw Exception("No valid configuration for ${userName.value}:${widgetId.value}")
                }
            }

    suspend fun addConfiguration(
        userName: UserName,
        widgetId: WidgetId,
        configuration: WidgetConfiguration,
    ): Result<Unit, DataError> =
        catchingData {
            dataStore.edit {
                it[configurationKey(userName, widgetId)] = configuration.toLocalModel()
            }
        }.mapSuccess { }

    suspend fun removeConfiguration(
        userName: UserName,
        widgetId: WidgetId,
    ): Result<Unit, DataError> =
        catchingData {
            dataStore.edit {
                it.remove(configurationKey(userName, widgetId))
            }
        }.mapSuccess { }

    fun defaultConfiguration(): WidgetConfiguration = WidgetConfiguration.default()

    private fun configurationKey(
        userName: UserName,
        widgetId: WidgetId,
    ) = stringPreferencesKey("${userName.value}$KEY_DELIMITER${widgetId.value}")
}
