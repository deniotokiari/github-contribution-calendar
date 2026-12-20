package pl.deniotokiari.githubcontributioncalendar.domain.usecase

import pl.deniotokiari.githubcontributioncalendar.core.Result
import pl.deniotokiari.githubcontributioncalendar.core.UseCase
import pl.deniotokiari.githubcontributioncalendar.core.mapFailure
import pl.deniotokiari.githubcontributioncalendar.data.repository.AppConfigurationRepository
import pl.deniotokiari.githubcontributioncalendar.domain.model.DomainError
import pl.deniotokiari.githubcontributioncalendar.domain.model.toDomain

/** The widget refresh interval in hours (Remote Config `repeat_interval`). */
class GetUpdateIntervalUseCase(
    private val appConfigurationRepository: AppConfigurationRepository,
) : UseCase<Unit, Result<Long, DomainError>> {
    override suspend fun invoke(params: Unit): Result<Long, DomainError> =
        appConfigurationRepository
            .getUpdateInterval()
            .mapFailure { it.toDomain() }
}
