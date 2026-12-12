package pl.deniotokiari.githubcontributioncalendar.data.datasource

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import pl.deniotokiari.githubcontributioncalendar.core.Result
import pl.deniotokiari.githubcontributioncalendar.core.catchingData
import pl.deniotokiari.githubcontributioncalendar.core.mapSuccess
import pl.deniotokiari.githubcontributioncalendar.core.misc.Logger
import pl.deniotokiari.githubcontributioncalendar.data.model.Contributions
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError
import pl.deniotokiari.githubcontributioncalendar.data.model.DateRange
import pl.deniotokiari.githubcontributioncalendar.data.model.UserContributions
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.Year
import pl.deniotokiari.githubcontributioncalendar.network.GitHubService
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val formatter = DateTimeFormatter.ISO_DATE_TIME
private const val DAYS_PER_RANGE = 365L

interface GitHubRemoteDataSource {
    fun getDateRangesFor(
        years: Year,
        now: LocalDateTime = LocalDateTime.now(),
    ): Result<List<DateRange>, DataError>

    suspend fun getUserContributions(
        userName: UserName,
        dateRanges: List<DateRange>,
    ): Result<Contributions, DataError>
}

class ApolloGitHubRemoteDataSource(
    private val gitHubService: GitHubService,
    private val appConfiguration: AppConfigurationRemoteDataSource,
) : GitHubRemoteDataSource {
    /**
     * Rolling windows of 365 days (the API's one-year limit), oldest first. The last one ends at [now]; each
     * earlier one ends right before the next one starts, so the ranges are contiguous and never overlap.
     * Timestamps are formatted without an offset, which GitHub reads as UTC.
     */
    override fun getDateRangesFor(
        years: Year,
        now: LocalDateTime,
    ): Result<List<DateRange>, DataError> =
        catchingData {
            val lastFrom = now.minusDays(DAYS_PER_RANGE - 1).with(LocalTime.MIN)

            Array<DateRange>(years.value) {
                val age = (years.value - it - 1).toLong()
                val from = lastFrom.minusDays(DAYS_PER_RANGE * age)
                val to = if (age == 0L) now else from.plusDays(DAYS_PER_RANGE).minusNanos(1)

                DateRange(from, to)
            }
        }.mapSuccess { it.toList() }

    override suspend fun getUserContributions(
        userName: UserName,
        dateRanges: List<DateRange>,
    ): Result<Contributions, DataError> =
        catchingData {
            // On a fresh install the first fetch may not have landed yet. Never send an unauthenticated request.
            appConfiguration.awaitActivation()
            check(appConfiguration.getGitHubToken().isNotEmpty()) { "GitHub token is not available in Remote Config" }

            dateRanges
                .map { (from, to) ->
                    val result =
                        gitHubService.queryUserContribution(
                            username = userName.value,
                            from = formatter.format(from),
                            to = formatter.format(to),
                        )

                    result ?: throw Exception("Null response from git hub service $from - $to")
                }.flatten()
        }.mapSuccess { Contributions(it) }
}

class GitHubLocalDataSource(
    private val dataStore: DataStore<Preferences>,
    private val logger: Logger,
) {
    fun allContributions(): Flow<Result<List<UserContributions>, DataError>> =
        dataStore.data.map { prefs ->
            catchingData {
                // Parse entry by entry: one malformed entry must not hide the valid ones.
                prefs.asMap().mapNotNull { (key, item) ->
                    try {
                        UserContributions(
                            userName = UserName(key.name),
                            contributions =
                                Contributions.fromLocalModel(item as? String)
                                    ?: throw Exception("Invalid contributions, key: ${key.name}"),
                        )
                    } catch (e: Exception) {
                        logger.error(e)
                        null
                    }
                }
            }
        }

    fun contributions(userName: UserName): Flow<Result<Contributions, DataError>> =
        // All users share one DataStore: only re-emit when this user's own entry changes.
        dataStore.data
            .map { it[stringPreferencesKey(userName.value)] }
            .distinctUntilChanged()
            .map { stored ->
                catchingData {
                    Contributions.fromLocalModel(stored)
                        ?: throw Exception("No contributions for ${userName.value}")
                }
            }

    suspend fun addContributions(
        userName: UserName,
        contributions: Contributions,
    ): Result<Unit, DataError> =
        catchingData {
            dataStore.edit {
                it[stringPreferencesKey(userName.value)] = contributions.toLocalModel()
            }
        }.mapSuccess { }

    suspend fun removeContributions(userName: UserName): Result<Unit, DataError> =
        catchingData {
            dataStore.edit {
                it.remove(stringPreferencesKey(userName.value))
            }
        }.mapSuccess { }
}
