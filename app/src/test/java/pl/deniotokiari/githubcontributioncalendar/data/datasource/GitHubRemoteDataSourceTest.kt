package pl.deniotokiari.githubcontributioncalendar.data.datasource

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.data.model.Contributions
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.Year
import pl.deniotokiari.githubcontributioncalendar.network.GitHubService
import java.time.LocalDateTime

class GitHubRemoteDataSourceTest {

    private val gitHubService: GitHubService = mockk()
    private val appConfiguration: AppConfigurationRemoteDataSource = mockk {
        coEvery { awaitActivation(any()) } returns Unit
        every { getGitHubToken() } returns "token"
    }
    private val dataSource = GitHubRemoteDataSource(gitHubService, appConfiguration)

    private val now = LocalDateTime.of(2026, 12, 5, 10, 30)
    private val user = UserName("octo")

    @Test
    fun `given no GitHub token, when getUserContributions, then Failed and no request is sent`() = runTest {
        // Given
        every { appConfiguration.getGitHubToken() } returns ""

        // When
        val result = dataSource.getUserContributions(user, listOf(now to now))

        // Then
        assertTrue(result is Failed)
        coVerify(exactly = 0) { gitHubService.queryUserContribution(any(), any(), any()) }
    }

    @Test
    fun `given one year, when getDateRangesFor, then a single range runs from January 1st to now`() {
        // When
        val result = dataSource.getDateRangesFor(Year(1), now)

        // Then
        assertEquals(Success(listOf(LocalDateTime.of(2026, 1, 1, 0, 0) to now)), result)
    }

    @Test
    fun `given three years, when getDateRangesFor, then one range per calendar year oldest first and the last ends now`() {
        // When
        val result = dataSource.getDateRangesFor(Year(3), now)

        // Then
        assertEquals(
            Success(
                listOf(
                    LocalDateTime.of(2024, 1, 1, 0, 0) to LocalDateTime.of(2024, 12, 31, 23, 59, 59, 999_999_999),
                    LocalDateTime.of(2025, 1, 1, 0, 0) to LocalDateTime.of(2025, 12, 31, 23, 59, 59, 999_999_999),
                    LocalDateTime.of(2026, 1, 1, 0, 0) to now,
                ),
            ),
            result,
        )
    }

    @Test
    fun `given zero years, when getDateRangesFor, then no ranges are returned`() {
        // When
        val result = dataSource.getDateRangesFor(Year(0), now)

        // Then
        assertEquals(Success(emptyList<Pair<LocalDateTime, LocalDateTime>>()), result)
    }

    @Test
    fun `given negative years, when getDateRangesFor, then a DataError is returned`() {
        // When
        val result = dataSource.getDateRangesFor(Year(-1), now)

        // Then
        assertTrue(result is Failed)
    }

    @Test
    fun `given several ranges, when getUserContributions, then each range is queried in order and colors are concatenated`() =
        runTest {
            // Given
            val first = LocalDateTime.of(2025, 1, 1, 0, 0) to LocalDateTime.of(2025, 12, 31, 23, 59, 59, 999_999_999)
            val second = LocalDateTime.of(2026, 1, 1, 0, 0) to now
            coEvery {
                gitHubService.queryUserContribution("octo", "2025-01-01T00:00:00", "2025-12-31T23:59:59.999999999")
            } returns listOf("#a", "#b")
            coEvery {
                gitHubService.queryUserContribution("octo", "2026-01-01T00:00:00", "2026-12-05T10:30:00")
            } returns listOf("#c")

            // When
            val result = dataSource.getUserContributions(user, listOf(first, second))

            // Then
            assertEquals(Success(Contributions(listOf("#a", "#b", "#c"))), result)
            coVerifyOrder {
                gitHubService.queryUserContribution("octo", "2025-01-01T00:00:00", any())
                gitHubService.queryUserContribution("octo", "2026-01-01T00:00:00", any())
            }
        }

    @Test
    fun `given no ranges, when getUserContributions, then empty contributions are returned without a query`() = runTest {
        // When
        val result = dataSource.getUserContributions(user, emptyList())

        // Then
        assertEquals(Success(Contributions(emptyList())), result)
        coVerify(exactly = 0) { gitHubService.queryUserContribution(any(), any(), any()) }
    }

    @Test
    fun `given the service returns null, when getUserContributions, then a DataError is returned`() = runTest {
        // Given
        coEvery { gitHubService.queryUserContribution(any(), any(), any()) } returns null

        // When
        val result = dataSource.getUserContributions(user, listOf(now.minusDays(1) to now))

        // Then
        assertTrue((result as Failed).value.throwable.message.orEmpty().startsWith("Null response"))
    }

    @Test
    fun `given the service throws, when getUserContributions, then the DataError keeps the exception`() = runTest {
        // Given
        val failure = IllegalStateException("No user in the contribution response")
        coEvery { gitHubService.queryUserContribution(any(), any(), any()) } throws failure

        // When
        val result = dataSource.getUserContributions(user, listOf(now.minusDays(1) to now))

        // Then
        assertSame(failure, ((result as Failed<DataError>).value).throwable)
    }
}
