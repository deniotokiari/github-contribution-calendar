package pl.deniotokiari.githubcontributioncalendar.domain.usecase

import androidx.glance.GlanceId
import pl.deniotokiari.githubcontributioncalendar.core.Result
import pl.deniotokiari.githubcontributioncalendar.core.mapFailure
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetId
import pl.deniotokiari.githubcontributioncalendar.data.repository.WidgetRepository
import pl.deniotokiari.githubcontributioncalendar.domain.model.DomainError
import pl.deniotokiari.githubcontributioncalendar.domain.model.toDomain

/**
 * Resolves the app widget id of a glance id. Not a [pl.deniotokiari.githubcontributioncalendar.core.UseCase]:
 * it is synchronous because Glance composables can't call suspend functions while composing.
 */
class GetAppWidgetIdUseCase(
    private val widgetRepository: WidgetRepository,
) {
    operator fun invoke(glanceId: GlanceId): Result<WidgetId, DomainError> =
        widgetRepository
            .getAppWidgetId(glanceId)
            .mapFailure { it.toDomain() }
}
