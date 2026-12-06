package pl.deniotokiari.githubcontributioncalendar.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.deniotokiari.githubcontributioncalendar.analytics.AppAnalytics
import pl.deniotokiari.githubcontributioncalendar.core.AppDispatchers
import pl.deniotokiari.githubcontributioncalendar.core.fold
import pl.deniotokiari.githubcontributioncalendar.core.misc.Logger
import pl.deniotokiari.githubcontributioncalendar.core.successOrNull
import pl.deniotokiari.githubcontributioncalendar.data.model.Contributions
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetId
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.GetAllContributionsUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.GetAllWidgetsConfigurationsUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.ReconcileWidgetsUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.RefreshContributionsUseCase

class HomeViewModel(
    private val getAllWidgetsConfigurationsUseCase: GetAllWidgetsConfigurationsUseCase,
    private val getAllContributionsUseCase: GetAllContributionsUseCase,
    private val refreshContributionsUseCase: RefreshContributionsUseCase,
    private val reconcileWidgetsUseCase: ReconcileWidgetsUseCase,
    private val appAnalytics: AppAnalytics,
    private val logger: Logger,
    private val dispatchers: AppDispatchers,
) : ViewModel() {
    private val _uiState = MutableStateFlow<UiState>(UiState.Loading)
    val uiState: StateFlow<UiState>
        get() = _uiState

    init {
        appAnalytics.trackHomeView()

        viewModelScope.launch(dispatchers.background) {
            // Drop configurations of widgets that no longer exist (restored backup, launcher without onDelete).
            reconcileWidgetsUseCase(Unit).fold(
                success = { },
                failed = { error -> logger.error(error.throwable) },
            )

            combine(
                getAllWidgetsConfigurationsUseCase(Unit),
                getAllContributionsUseCase(Unit),
            ) { configurationsResult, contributionsResult ->
                // Missing contributions only mean empty grids; missing configurations mean nothing to show.
                val contributions =
                    contributionsResult.fold(
                        success = { items -> items.associate { (userName, colors) -> userName to colors } },
                        failed = { error ->
                            logger.error(error.throwable)
                            emptyMap()
                        },
                    )

                // null: configurations could not be read, so keep whatever is on screen.
                configurationsResult.fold(
                    success = { items ->
                        items.associate { (userName, widgetId, config) -> (widgetId to userName) to config }
                    },
                    failed = { error ->
                        logger.error(error.throwable)
                        null
                    },
                ) to contributions
            }.collect { (configurations, contributions) ->
                _uiState.update { state ->
                    if (configurations == null) {
                        // Reading failed: don't claim there are no widgets. Keep the last state.
                        state
                    } else if (configurations.isEmpty()) {
                        UiState.Empty
                    } else {
                        UiState.Content(
                            configurations = configurations,
                            contributions = contributions,
                            refreshing = (state as? UiState.Content)?.refreshing ?: false,
                        )
                    }
                }
            }
        }
    }

    private var refreshJob: Job? = null

    fun refreshUsersContributions() {
        // Ignore a new refresh while one is running.
        if (refreshJob?.isActive == true) return

        refreshJob =
            viewModelScope.launch(dispatchers.background) {
                _uiState.update { state ->
                    (state as? UiState.Content)?.copy(refreshing = true) ?: state
                }

                val size = refreshContributionsUseCase(null).successOrNull()?.value

                appAnalytics.trackHomeRefresh(size ?: 0)

                _uiState.update { state ->
                    (state as? UiState.Content)?.copy(refreshing = false) ?: state
                }
            }
    }

    sealed interface UiState {
        data object Loading : UiState

        data object Empty : UiState

        data class Content(
            val configurations: Map<Pair<WidgetId, UserName>, WidgetConfiguration>,
            val contributions: Map<UserName, Contributions>,
            val refreshing: Boolean,
        ) : UiState

        data class Widget(
            val name: String,
            val widgetId: Int,
            val config: WidgetConfiguration,
            val contributions: Contributions,
        )

        val Content.items: List<Widget>
            get() =
                configurations.map { (key, value) ->
                    val (widgetId, userName) = key
                    val contributions = contributions[userName]

                    Widget(
                        name = userName.value,
                        widgetId = widgetId.value,
                        config = value,
                        contributions = contributions ?: Contributions(emptyList()),
                    )
                }
    }
}
