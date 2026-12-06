package pl.deniotokiari.githubcontributioncalendar.domain.usecase

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import pl.deniotokiari.githubcontributioncalendar.core.FlowUseCase
import pl.deniotokiari.githubcontributioncalendar.core.Result
import pl.deniotokiari.githubcontributioncalendar.core.mapFailure
import pl.deniotokiari.githubcontributioncalendar.data.model.StoredWidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.repository.WidgetRepository
import pl.deniotokiari.githubcontributioncalendar.domain.model.DomainError
import pl.deniotokiari.githubcontributioncalendar.domain.model.toDomain

class GetAllWidgetsConfigurationsUseCase(
    private val widgetRepository: WidgetRepository,
) : FlowUseCase<Unit, Result<List<StoredWidgetConfiguration>, DomainError>> {
    override fun invoke(params: Unit): Flow<Result<List<StoredWidgetConfiguration>, DomainError>> =
        widgetRepository.allConfigurations().map { result -> result.mapFailure { it.toDomain() } }
}
