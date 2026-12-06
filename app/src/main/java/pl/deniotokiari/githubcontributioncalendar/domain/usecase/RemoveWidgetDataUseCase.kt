package pl.deniotokiari.githubcontributioncalendar.domain.usecase

import kotlinx.coroutines.flow.first
import pl.deniotokiari.githubcontributioncalendar.core.Result
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.core.UseCase
import pl.deniotokiari.githubcontributioncalendar.core.flatMap
import pl.deniotokiari.githubcontributioncalendar.core.mapFailure
import pl.deniotokiari.githubcontributioncalendar.data.repository.ContributionsRepository
import pl.deniotokiari.githubcontributioncalendar.data.repository.WidgetRepository
import pl.deniotokiari.githubcontributioncalendar.domain.model.DomainError
import pl.deniotokiari.githubcontributioncalendar.domain.model.WidgetIdentifiers
import pl.deniotokiari.githubcontributioncalendar.domain.model.toDomain

class RemoveWidgetDataUseCase(
    private val contributionsRepository: ContributionsRepository,
    private val widgetRepository: WidgetRepository,
) : UseCase<WidgetIdentifiers, Result<Unit, DomainError>> {
    override suspend fun invoke(params: WidgetIdentifiers): Result<Unit, DomainError> =
        widgetRepository
            .removeConfiguration(
                userName = params.userName,
                widgetId = params.widgetId,
            ).flatMap {
                // Contributions are cached per user: keep them while another widget of the user remains.
                widgetRepository.allConfigurations().first()
            }.flatMap { configurations ->
                val userHasOtherWidgets = configurations.any { it.userName == params.userName }

                if (userHasOtherWidgets) {
                    Success(Unit)
                } else {
                    contributionsRepository.removeContributions(params.userName)
                }
            }.mapFailure { it.toDomain() }
}
