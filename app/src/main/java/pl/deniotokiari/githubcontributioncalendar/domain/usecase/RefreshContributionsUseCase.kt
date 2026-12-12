package pl.deniotokiari.githubcontributioncalendar.domain.usecase

import androidx.glance.GlanceId
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Result
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.core.UseCase
import pl.deniotokiari.githubcontributioncalendar.core.flatMap
import pl.deniotokiari.githubcontributioncalendar.core.fold
import pl.deniotokiari.githubcontributioncalendar.core.mapFailure
import pl.deniotokiari.githubcontributioncalendar.core.mapSuccess
import pl.deniotokiari.githubcontributioncalendar.core.success
import pl.deniotokiari.githubcontributioncalendar.core.successOrNull
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.Year
import pl.deniotokiari.githubcontributioncalendar.data.repository.AppConfigurationRepository
import pl.deniotokiari.githubcontributioncalendar.data.repository.ContributionsRepository
import pl.deniotokiari.githubcontributioncalendar.data.repository.WidgetRepository
import pl.deniotokiari.githubcontributioncalendar.domain.model.Count
import pl.deniotokiari.githubcontributioncalendar.domain.model.DomainError
import pl.deniotokiari.githubcontributioncalendar.domain.model.toDomain

/**
 * Refreshes contributions once per user (the repository stores them) and re-renders every widget of that user.
 * Params: the users to refresh, or null for every user that has a widget.
 * Returns the number of widgets updated with non-empty data, or the first failure when any user's refresh
 * failed (the other users are still updated).
 */
class RefreshContributionsUseCase(
    private val widgetRepository: WidgetRepository,
    private val appConfigurationRepository: AppConfigurationRepository,
    private val contributionsRepository: ContributionsRepository,
) : UseCase<Set<UserName>?, Result<Count, DomainError>> {
    override suspend fun invoke(params: Set<UserName>?): Result<Count, DomainError> =
        widgetRepository
            .getAllGlanceIds()
            .flatMap { ids ->
                appConfigurationRepository
                    .getYears()
                    .mapSuccess { years -> ids to years }
            }.flatMap { (ids, years) ->
                // A widget without a user name can't be refreshed by retrying, so it isn't a failure.
                val widgetsByUser: Map<UserName, List<GlanceId>> =
                    ids
                        .mapNotNull { id -> widgetRepository.getUserName(id).successOrNull()?.let { it to id } }
                        .filter { (userName, _) -> params == null || userName in params }
                        .groupBy({ it.first }, { it.second })

                val semaphore = Semaphore(MAX_CONCURRENT_FETCHES)
                val results: List<Result<Int, DataError>> =
                    coroutineScope {
                        widgetsByUser
                            .map { (userName, widgetIds) ->
                                async {
                                    semaphore.withPermit { refreshUser(userName, widgetIds, years) }
                                }
                            }.awaitAll()
                    }

                var count = 0
                var firstFailure: Failed<DataError>? = null

                results.forEach { result ->
                    result.fold(
                        success = { count += it },
                        failed = { error -> if (firstFailure == null) firstFailure = Failed(error) },
                    )
                }

                // Every user was attempted. If any failed, report the first failure so the worker retries
                // (the refresh is idempotent); the users that succeeded are already updated.
                val failure = firstFailure
                failure ?: Count(count).success()
            }.mapFailure { it.toDomain() }

    private suspend fun refreshUser(
        userName: UserName,
        widgetIds: List<GlanceId>,
        years: Year,
    ): Result<Int, DataError> =
        contributionsRepository.updateContributions(userName, years).flatMap { contributions ->
            // Keep what the widgets already show when the API returns nothing.
            if (contributions.colors.isEmpty()) {
                return@flatMap Success(0)
            }

            var updated = 0
            var firstFailure: Failed<DataError>? = null

            widgetIds.forEach { id ->
                widgetRepository
                    .updateWidget(id)
                    .fold(
                        success = { updated++ },
                        failed = { error -> if (firstFailure == null) firstFailure = Failed(error) },
                    )
            }

            val failure = firstFailure
            failure ?: Success(updated)
        }

    private companion object {
        const val MAX_CONCURRENT_FETCHES = 3
    }
}
