package pl.deniotokiari.githubcontributioncalendar.domain.usecase

import pl.deniotokiari.githubcontributioncalendar.core.Result
import pl.deniotokiari.githubcontributioncalendar.core.UseCase
import pl.deniotokiari.githubcontributioncalendar.core.flatMap
import pl.deniotokiari.githubcontributioncalendar.core.mapFailure
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetId
import pl.deniotokiari.githubcontributioncalendar.data.repository.WidgetRepository
import pl.deniotokiari.githubcontributioncalendar.domain.model.DomainError
import pl.deniotokiari.githubcontributioncalendar.domain.model.toDomain

class GetWidgetUserNameUseCase(
    private val widgetRepository: WidgetRepository,
) : UseCase<WidgetId, Result<UserName, DomainError>> {
    override suspend fun invoke(params: WidgetId): Result<UserName, DomainError> =
        widgetRepository
            .getGlanceId(params)
            .flatMap { widgetRepository.getUserName(it) }
            .mapFailure { it.toDomain() }
}
