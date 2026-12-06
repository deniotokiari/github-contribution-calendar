package pl.deniotokiari.githubcontributioncalendar.domain.usecase

import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Result
import pl.deniotokiari.githubcontributioncalendar.core.UseCase
import pl.deniotokiari.githubcontributioncalendar.core.flatMap
import pl.deniotokiari.githubcontributioncalendar.core.fold
import pl.deniotokiari.githubcontributioncalendar.core.mapSuccess
import pl.deniotokiari.githubcontributioncalendar.core.success
import pl.deniotokiari.githubcontributioncalendar.data.repository.AppConfigurationRepository
import pl.deniotokiari.githubcontributioncalendar.data.repository.ContributionsRepository
import pl.deniotokiari.githubcontributioncalendar.data.repository.WidgetRepository
import pl.deniotokiari.githubcontributioncalendar.domain.model.DomainError
import pl.deniotokiari.githubcontributioncalendar.domain.model.WidgetIdentifiers
import pl.deniotokiari.githubcontributioncalendar.domain.model.toDomain

class SetUpWidgetUseCase(
    private val widgetRepository: WidgetRepository,
    private val contributionsRepository: ContributionsRepository,
    private val appConfigurationRepository: AppConfigurationRepository,
) : UseCase<WidgetIdentifiers, Result<Unit, DomainError>> {
    override suspend fun invoke(params: WidgetIdentifiers): Result<Unit, DomainError> =
        widgetRepository
            .getGlanceId(params.widgetId)
            .flatMap { glanceId ->
                // Persist the identity and default config first, so a failed fetch leaves a widget
                // that the worker and the retry action can recover.
                val configuration = widgetRepository.defaultConfiguration()

                widgetRepository
                    .setWidgetIdentity(
                        glanceId = glanceId,
                        userName = params.userName,
                        widgetId = params.widgetId,
                    ).flatMap {
                        widgetRepository.addConfiguration(params.userName, params.widgetId, configuration)
                    }.mapSuccess { glanceId }
            }.flatMap { glanceId ->
                val fetched =
                    appConfigurationRepository
                        .getYears()
                        .flatMap { years -> contributionsRepository.updateContributions(params.userName, years) }
                        .mapSuccess { }

                // Render only after the fetch: before it the widget has an identity but no contributions,
                // which would look like a failed load. After a failed fetch render anyway, so the widget
                // shows the retry state.
                val rendered = widgetRepository.updateWidget(glanceId)

                if (fetched is Failed) fetched else rendered
            }.fold(
                success = { Unit.success() },
                failed = { it.toDomain().let(::Failed) },
            )
}
