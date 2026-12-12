package pl.deniotokiari.githubcontributioncalendar.domain.usecase

import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Result
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.core.UseCase
import pl.deniotokiari.githubcontributioncalendar.core.flatMap
import pl.deniotokiari.githubcontributioncalendar.core.fold
import pl.deniotokiari.githubcontributioncalendar.core.mapFailure
import pl.deniotokiari.githubcontributioncalendar.core.mapSuccess
import pl.deniotokiari.githubcontributioncalendar.core.success
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError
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
    private val removeWidgetDataUseCase: RemoveWidgetDataUseCase,
) : UseCase<WidgetIdentifiers, Result<Unit, DomainError>> {
    override suspend fun invoke(params: WidgetIdentifiers): Result<Unit, DomainError> =
        widgetRepository
            .getGlanceId(params.widgetId)
            .flatMap { glanceId ->
                // Persist the identity and default config first, so a failed fetch leaves a widget
                // that the worker and the retry action can recover.
                val configuration = widgetRepository.defaultConfiguration()

                // Reconfigured to another user: first drop the old user's configuration and, if no other
                // widget uses that user, its cached contributions. Done before any write, so a failure
                // changes nothing and a retry still sees the old user.
                val previousUser = (widgetRepository.getUserName(glanceId) as? Success)?.value
                val cleaned: Result<Unit, DomainError> =
                    if (previousUser != null && previousUser != params.userName) {
                        removeWidgetDataUseCase(WidgetIdentifiers(previousUser, params.widgetId))
                    } else {
                        Success(Unit)
                    }

                cleaned
                    .mapFailure { DataError(it.throwable) }
                    .flatMap {
                        widgetRepository.setWidgetIdentity(
                            glanceId = glanceId,
                            userName = params.userName,
                            widgetId = params.widgetId,
                        )
                    }.flatMap {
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
