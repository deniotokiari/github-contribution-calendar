package pl.deniotokiari.githubcontributioncalendar.domain.usecase

import kotlinx.coroutines.flow.first
import pl.deniotokiari.githubcontributioncalendar.core.Result
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.core.UseCase
import pl.deniotokiari.githubcontributioncalendar.core.flatMap
import pl.deniotokiari.githubcontributioncalendar.core.mapFailure
import pl.deniotokiari.githubcontributioncalendar.core.mapSuccess
import pl.deniotokiari.githubcontributioncalendar.data.datasource.WidgetConfigurationDataStore
import pl.deniotokiari.githubcontributioncalendar.data.datasource.WidgetDataSource
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError
import pl.deniotokiari.githubcontributioncalendar.data.repository.ContributionsRepository
import pl.deniotokiari.githubcontributioncalendar.domain.model.Count
import pl.deniotokiari.githubcontributioncalendar.domain.model.DomainError
import pl.deniotokiari.githubcontributioncalendar.domain.model.toDomain

/**
 * Removes configurations whose widget is no longer placed on the home screen, and the cached contributions
 * of users left without any widget. Returns the number of removed configurations.
 */
class ReconcileWidgetsUseCase(
    private val widgetDataSource: WidgetDataSource,
    private val configurationDataStore: WidgetConfigurationDataStore,
    private val contributionsRepository: ContributionsRepository
) : UseCase<Unit, Result<Count, DomainError>> {
    override suspend fun invoke(params: Unit): Result<Count, DomainError> =
        widgetDataSource.getAllAppWidgetIds()
            .flatMap { liveIds ->
                configurationDataStore.allConfigurations().first()
                    .mapSuccess { configurations -> liveIds.toSet() to configurations }
            }
            .flatMap { (liveIds, configurations) ->
                val orphans = configurations.filter { (key, _) -> key.second !in liveIds }
                val remainingUsers = configurations.filter { (key, _) -> key.second in liveIds }
                    .map { (key, _) -> key.first }
                    .toSet()
                val orphanUsers = orphans.map { (key, _) -> key.first }.distinct()

                var result: Result<Unit, DataError> = Success(Unit)

                for ((key, _) in orphans) {
                    result = result.flatMap { configurationDataStore.removeConfiguration(key.first, key.second) }
                }

                for (user in orphanUsers.filter { it !in remainingUsers }) {
                    result = result.flatMap { contributionsRepository.removeContributions(user) }
                }

                result.mapSuccess { Count(orphans.size) }
            }
            .mapFailure { it.toDomain() }
}
