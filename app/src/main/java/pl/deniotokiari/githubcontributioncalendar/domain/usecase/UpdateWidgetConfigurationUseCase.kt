package pl.deniotokiari.githubcontributioncalendar.domain.usecase

import pl.deniotokiari.githubcontributioncalendar.core.Result
import pl.deniotokiari.githubcontributioncalendar.core.UseCase
import pl.deniotokiari.githubcontributioncalendar.core.flatMap
import pl.deniotokiari.githubcontributioncalendar.core.mapFailure
import pl.deniotokiari.githubcontributioncalendar.core.mapSuccess
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.repository.WidgetRepository
import pl.deniotokiari.githubcontributioncalendar.domain.model.DomainError
import pl.deniotokiari.githubcontributioncalendar.domain.model.WidgetIdentifiers
import pl.deniotokiari.githubcontributioncalendar.domain.model.toDomain

class UpdateWidgetConfigurationUseCase(
    private val widgetRepository: WidgetRepository,
) : UseCase<UpdateWidgetConfigurationUseCase.Params, Result<Unit, DomainError>> {
    override suspend fun invoke(params: Params): Result<Unit, DomainError> =
        widgetRepository
            .getGlanceId(params.widgetIdentifiers.widgetId)
            .flatMap { id ->
                widgetRepository
                    .addConfiguration(
                        params.widgetIdentifiers.userName,
                        params.widgetIdentifiers.widgetId,
                        params.widgetConfiguration,
                    ).mapSuccess { id }
            }.flatMap {
                widgetRepository.updateWidget(it)
            }.mapFailure { it.toDomain() }

    data class Params(
        val widgetIdentifiers: WidgetIdentifiers,
        val widgetConfiguration: WidgetConfiguration,
    )
}
