package pl.deniotokiari.githubcontributioncalendar.testutil

import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Result
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.data.datasource.GitHubRemoteDataSource
import pl.deniotokiari.githubcontributioncalendar.data.model.Contributions
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError
import pl.deniotokiari.githubcontributioncalendar.data.model.DateRange
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.Year
import java.time.LocalDateTime

class FakeGitHubRemoteDataSource : GitHubRemoteDataSource {
    override fun getDateRangesFor(
        years: Year,
        now: LocalDateTime,
    ): Result<List<DateRange>, DataError> = Success(listOf(DateRange(now.minusDays(365), now)))

    override suspend fun getUserContributions(
        userName: UserName,
        dateRanges: List<DateRange>,
    ): Result<Contributions, DataError> =
        when (userName.value) {
            Fixtures.USER_WITH_DATA -> Success(Contributions(Fixtures.COLORS))
            Fixtures.USER_EMPTY -> Success(Contributions(emptyList()))
            else -> Failed(DataError(IllegalStateException("fake failure")))
        }
}
