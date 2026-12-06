package pl.deniotokiari.githubcontributioncalendar.domain.usecase

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import pl.deniotokiari.githubcontributioncalendar.core.FlowUseCase
import pl.deniotokiari.githubcontributioncalendar.core.Result
import pl.deniotokiari.githubcontributioncalendar.core.combineResult
import pl.deniotokiari.githubcontributioncalendar.core.mapFailure
import pl.deniotokiari.githubcontributioncalendar.data.repository.WidgetRepository
import pl.deniotokiari.githubcontributioncalendar.data.repository.ContributionsRepository
import pl.deniotokiari.githubcontributioncalendar.domain.model.DomainError
import pl.deniotokiari.githubcontributioncalendar.domain.model.toDomain
import pl.deniotokiari.githubcontributioncalendar.domain.model.WidgetConfigurationWithContributions

class GetAllWidgetsConfigurationsWithContributionsUseCase(
    private val widgetRepository: WidgetRepository,
    private val contributionsRepository: ContributionsRepository
) :
    FlowUseCase<Unit, Result<List<WidgetConfigurationWithContributions>, DomainError>> {
    override fun invoke(params: Unit): Flow<Result<List<WidgetConfigurationWithContributions>, DomainError>> =
        combine(
            widgetRepository.allConfigurations(),
            contributionsRepository.allContributions()
        ) { configurationsResult, contributionsResult ->
            combineResult(
                configurationsResult,
                contributionsResult) { configurations, contributions ->
                configurations.mapNotNull { (widgetUserName, widgetId, configuration) ->
                    val contribution = contributions.firstOrNull { (userName, _) ->
                        userName == widgetUserName.value
                    }?.second

                    contribution?.let {
                        WidgetConfigurationWithContributions(
                            configuration = configuration,
                            contributions = it,
                            userName = widgetUserName,
                            widgetId = widgetId
                        )
                    }
                }
            }.mapFailure { it.toDomain() }
        }
}