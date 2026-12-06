package pl.deniotokiari.githubcontributioncalendar.data.datasource

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import pl.deniotokiari.githubcontributioncalendar.core.Result
import pl.deniotokiari.githubcontributioncalendar.core.asFailed
import pl.deniotokiari.githubcontributioncalendar.core.success
import pl.deniotokiari.githubcontributioncalendar.data.model.Contributions
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.Year
import pl.deniotokiari.githubcontributioncalendar.network.GitHubService
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val formatter = DateTimeFormatter.ISO_DATE_TIME
private const val DAYS_PER_RANGE = 365L

class GitHubRemoteDataSource(
    private val gitHubService: GitHubService,
    private val appConfiguration: AppConfigurationRemoteDataSource
) {
    /**
     * Rolling windows of 365 days (the API's one-year limit), oldest first. The last one ends at [now]; each
     * earlier one ends right before the next one starts, so the ranges are contiguous and never overlap.
     * Timestamps are formatted without an offset, which GitHub reads as UTC.
     */
    fun getDateRangesFor(
        years: Year,
        now: LocalDateTime = LocalDateTime.now()
    ): Result<List<Pair<LocalDateTime, LocalDateTime>>, DataError> =
        runCatching {
            val lastFrom = now.minusDays(DAYS_PER_RANGE - 1).with(LocalTime.MIN)

            Array<Pair<LocalDateTime, LocalDateTime>>(years.value) {
                val age = (years.value - it - 1).toLong()
                val from = lastFrom.minusDays(DAYS_PER_RANGE * age)
                val to = if (age == 0L) now else from.plusDays(DAYS_PER_RANGE).minusNanos(1)

                Pair(from, to)
            }
        }.fold(
            onSuccess = { it.toList().success() },
            onFailure = { it.asFailed(::DataError) }
        )

    suspend fun getUserContributions(
        userName: UserName,
        dateRanges: List<Pair<LocalDateTime, LocalDateTime>>
    ): Result<Contributions, DataError> = runCatching {
        // On a fresh install the first fetch may not have landed yet. Never send an unauthenticated request.
        appConfiguration.awaitActivation()
        check(appConfiguration.getGitHubToken().isNotEmpty()) { "GitHub token is not available in Remote Config" }

        dateRanges.map { (from, to) ->
            val result = gitHubService.queryUserContribution(
                username = userName.value,
                from = formatter.format(from),
                to = formatter.format(to)
            )

            result ?: throw Exception("Null response from git hub service $from - $to")
        }.flatten()
    }.fold(
        onSuccess = { Contributions(it).success() },
        onFailure = { it.asFailed(::DataError) }
    )
}

class GitHubLocalDataSource(
    private val dataStore: DataStore<Preferences>
) {
    fun allContributions(): Flow<Result<List<Pair<String, Contributions>>, DataError>> =
        dataStore.data.map { prefs ->
            runCatching {
                prefs.asMap().map { (key, item) ->
                    val userName = key.name
                    val contributions = Contributions.fromLocalModel(item)

                    userName to contributions
                }
            }.fold(
                onSuccess = { it.success() },
                onFailure = { it.asFailed(::DataError) }
            )
        }

    fun contributions(userName: UserName): Flow<Result<Contributions, DataError>> = dataStore.data.map {
        runCatching { Contributions.fromLocalModel(it[stringPreferencesKey(userName.value)]) }.fold(
            onSuccess = { it.success() },
            onFailure = { it.asFailed(::DataError) }
        )
    }

    suspend fun addContributions(userName: UserName, contributions: Contributions): Result<Unit, DataError> =
        runCatching {
            dataStore.edit {
                it[stringPreferencesKey(userName.value)] = contributions.toLocalModel()
            }
        }.fold(
            onSuccess = { Unit.success() },
            onFailure = { it.asFailed(::DataError) }
        )

    suspend fun removeContributions(userName: UserName): Result<Unit, DataError> = runCatching {
        dataStore.edit {
            it.remove(stringPreferencesKey(userName.value))
        }
    }.fold(
        onSuccess = { Unit.success() },
        onFailure = { it.asFailed(::DataError) }
    )
}