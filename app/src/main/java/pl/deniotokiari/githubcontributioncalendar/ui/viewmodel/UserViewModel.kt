package pl.deniotokiari.githubcontributioncalendar.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.deniotokiari.githubcontributioncalendar.analytics.AppAnalytics
import pl.deniotokiari.githubcontributioncalendar.core.AppDispatchers
import pl.deniotokiari.githubcontributioncalendar.core.ApplicationScope
import pl.deniotokiari.githubcontributioncalendar.core.fold
import pl.deniotokiari.githubcontributioncalendar.core.mapFailure
import pl.deniotokiari.githubcontributioncalendar.core.misc.Logger
import pl.deniotokiari.githubcontributioncalendar.data.model.BlockSize
import pl.deniotokiari.githubcontributioncalendar.data.model.Contributions
import pl.deniotokiari.githubcontributioncalendar.data.model.Opacity
import pl.deniotokiari.githubcontributioncalendar.data.model.Padding
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetId
import pl.deniotokiari.githubcontributioncalendar.domain.model.WidgetIdentifiers
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.GetWidgetsConfigurationsWithContributionsUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.RefreshContributionsUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.UpdateWidgetConfigurationUseCase

class UserViewModel(
    private val user: String,
    private val widgetId: Int,
    private val appAnalytics: AppAnalytics,
    private val updateWidgetConfigurationUseCase: UpdateWidgetConfigurationUseCase,
    private val refreshContributionsUseCase: RefreshContributionsUseCase,
    getWidgetsConfigurationsWithContributionsUseCase: GetWidgetsConfigurationsWithContributionsUseCase,
    private val logger: Logger,
    private val dispatchers: AppDispatchers,
    private val applicationScope: ApplicationScope,
) : ViewModel() {
    private val _uiState = MutableStateFlow(UiState.default(user = user))
    val uiState: StateFlow<UiState>
        get() = _uiState
    private var updateWidgetConfigurationJob: Job? = null

    @Volatile
    private var pendingConfiguration: WidgetConfiguration? = null

    init {
        appAnalytics.trackUserView(user)

        viewModelScope.launch(dispatchers.background) {
            getWidgetsConfigurationsWithContributionsUseCase(
                WidgetIdentifiers(
                    userName = UserName(user),
                    widgetId = WidgetId(widgetId),
                ),
            ).collect { result ->
                result.fold(
                    success = { configurationWithContributions ->
                        _uiState.update { state ->
                            state.copy(
                                contributions = configurationWithContributions.contributions,
                                config = configurationWithContributions.configuration,
                            )
                        }
                    },
                    failed = { error ->
                        logger.error(error.throwable)

                        _uiState.update { it.copy(refreshing = false) }
                    },
                )
            }
        }
    }

    fun refreshUserContribution() {
        viewModelScope.launch(dispatchers.background) {
            _uiState.update { it.copy(refreshing = true) }

            refreshContributionsUseCase(setOf(UserName(user))).mapFailure { logger.error(it.throwable) }

            appAnalytics.trackUserRefresh(user)

            _uiState.update { it.copy(refreshing = false) }
        }
    }

    fun updateOpacity(value: Int) {
        updateWidgetConfiguration(uiState.value.config.copy(opacity = Opacity(value)))
    }

    fun updatePadding(value: Int) {
        updateWidgetConfiguration(uiState.value.config.copy(padding = Padding(value)))
    }

    fun updateBlockSize(value: Int) {
        updateWidgetConfiguration(uiState.value.config.copy(blockSize = BlockSize(value)))
    }

    private fun updateWidgetConfiguration(configuration: WidgetConfiguration) {
        _uiState.value = _uiState.value.copy(config = configuration)
        pendingConfiguration = configuration

        updateWidgetConfigurationJob?.cancel()

        updateWidgetConfigurationJob =
            viewModelScope.launch(dispatchers.background) {
                delay(300L)

                // The write must finish even if the screen is left meanwhile.
                withContext(NonCancellable) { persistPendingConfiguration() }
            }
    }

    override fun onCleared() {
        // A change made less than the debounce time before leaving is still stored.
        if (pendingConfiguration != null) {
            applicationScope.launch(dispatchers.background) { persistPendingConfiguration() }
        }
    }

    private suspend fun persistPendingConfiguration() {
        val configuration = pendingConfiguration ?: return
        pendingConfiguration = null

        updateWidgetConfigurationUseCase(
            UpdateWidgetConfigurationUseCase.Params(
                widgetIdentifiers =
                    WidgetIdentifiers(
                        userName = UserName(user),
                        widgetId = WidgetId(widgetId),
                    ),
                widgetConfiguration = configuration,
            ),
        ).mapFailure { logger.error(it.throwable) }

        appAnalytics.trackWidgetConfigUpdate(user, configuration)
    }

    data class UiState(
        val userName: UserName,
        val contributions: Contributions,
        val config: WidgetConfiguration,
        val refreshing: Boolean,
    ) {
        companion object {
            fun default(user: String) =
                UiState(
                    userName = UserName(user),
                    contributions = Contributions(emptyList()),
                    config = WidgetConfiguration.default(),
                    refreshing = false,
                )
        }
    }
}
