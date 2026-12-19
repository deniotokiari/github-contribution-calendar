package pl.deniotokiari.githubcontributioncalendar.domain.usecase

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import pl.deniotokiari.githubcontributioncalendar.core.FlowUseCase
import pl.deniotokiari.githubcontributioncalendar.core.Result
import pl.deniotokiari.githubcontributioncalendar.core.mapFailure
import pl.deniotokiari.githubcontributioncalendar.core.mapSuccess
import pl.deniotokiari.githubcontributioncalendar.core.successOrNull
import pl.deniotokiari.githubcontributioncalendar.data.repository.ContributionsRepository
import pl.deniotokiari.githubcontributioncalendar.data.repository.WidgetRepository
import pl.deniotokiari.githubcontributioncalendar.domain.model.DomainError
import pl.deniotokiari.githubcontributioncalendar.domain.model.WidgetIdentifiers
import pl.deniotokiari.githubcontributioncalendar.domain.model.WidgetRenderData
import pl.deniotokiari.githubcontributioncalendar.domain.model.toDomain

/**
 * Failed when the widget's configuration can't be read. A contributions failure is not an error here:
 * it gives a [WidgetRenderData] with null contributions, so the widget can offer a retry.
 */
class GetWidgetRenderDataUseCase(
    private val widgetRepository: WidgetRepository,
    private val contributionsRepository: ContributionsRepository,
) : FlowUseCase<WidgetIdentifiers, Result<WidgetRenderData, DomainError>> {
    override fun invoke(params: WidgetIdentifiers): Flow<Result<WidgetRenderData, DomainError>> =
        widgetRepository
            .configuration(params.userName, params.widgetId)
            .combine(contributionsRepository.contributions(params.userName)) { configuration, contributions ->
                configuration
                    .mapSuccess { WidgetRenderData(configuration = it, contributions = contributions.successOrNull()) }
                    .mapFailure { it.toDomain() }
            }
}
