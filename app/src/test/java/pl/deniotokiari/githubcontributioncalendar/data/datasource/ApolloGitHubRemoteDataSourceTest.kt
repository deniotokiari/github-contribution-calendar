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
import pl.deniotokiari.githubcontributioncalendar.data.model.DateRange
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.Year
import pl.deniotokiari.githubcontributioncalendar.network.GitHubService
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

class ApolloGitHubRemoteDataSourceTest {
    private val gitHubService: GitHubService = mockk()
    private val appConfiguration: AppConfigurationRemoteDataSource =
        mockk {
            coEvery { awaitActivation(any()) } returns Unit
            every { getGitHubToken() } returns "token"
        }
    private val dataSource = ApolloGitHubRemoteDataSource(gitHubService, appConfiguration)

    private val now = LocalDateTime.of(2026, 12, 5, 10, 30)
    private val user = UserName("octo")

    @Test
    fun `given no GitHub token, when getUserContributions, then Failed and no request is sent`() =
        runTest {
            // Given
            every { appConfiguration.getGitHubToken() } returns ""

            // When
            val result = dataSource.getUserContributions(user, listOf(DateRange(now, now)))

            // Then
            assertTrue(result is Failed)
            coVerify(exactly = 0) { gitHubService.queryUserContribution(any(), any(), any()) }
        }

    @Test
    fun `given one year on January 3rd, when getDateRangesFor, then a single 365-day range ends now`() {
        // Given
        val jan3 = LocalDateTime.of(2027, 1, 3, 10, 30)

        // When
        val result = dataSource.getDateRangesFor(Year(1), jan3)

        // Then
        assertEquals(Success(listOf(DateRange(LocalDateTime.of(2026, 1, 4, 0, 0), jan3))), result)
        val (from, to) = (result as Success).value.single()
        assertEquals(365, ChronoUnit.DAYS.between(from.toLocalDate(), to.toLocalDate()) + 1)
    }

    @Test
    fun `given two years, when getDateRangesFor, then ranges are contiguous, non-overlapping and the last ends now`() {
        // When
        val result = dataSource.getDateRangesFor(Year(2), now)

        // Then
        val ranges = (result as Success).value
        assertEquals(2, ranges.size)
        val (first, second) = ranges
        assertEquals(LocalDateTime.of(2025, 12, 6, 0, 0), second.from)
        assertEquals(now, second.to)
        assertEquals(LocalDateTime.of(2024, 12, 6, 0, 0), first.from)
        assertEquals(second.from.minusNanos(1), first.to)
    }

    @Test
    fun `given zero years, when getDateRangesFor, then no ranges are returned`() {
        // When
        val result = dataSource.getDateRangesFor(Year(0), now)

        // Then
        assertEquals(Success(emptyList<DateRange>()), result)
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
            val first = DateRange(LocalDateTime.of(2025, 1, 1, 0, 0), LocalDateTime.of(2025, 12, 31, 23, 59, 59, 999_999_999))
            val second = DateRange(LocalDateTime.of(2026, 1, 1, 0, 0), now)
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
    fun `given no ranges, when getUserContributions, then empty contributions are returned without a query`() =
        runTest {
            // When
            val result = dataSource.getUserContributions(user, emptyList())

            // Then
            assertEquals(Success(Contributions(emptyList())), result)
            coVerify(exactly = 0) { gitHubService.queryUserContribution(any(), any(), any()) }
        }

    @Test
    fun `given the service returns null, when getUserContributions, then a DataError is returned`() =
        runTest {
            // Given
            coEvery { gitHubService.queryUserContribution(any(), any(), any()) } returns null

            // When
            val result = dataSource.getUserContributions(user, listOf(DateRange(now.minusDays(1), now)))

            // Then
            assertTrue(
                (result as Failed)
                    .value.throwable.message
                    .orEmpty()
                    .startsWith("Null response"),
            )
        }

    @Test
    fun `given the service throws, when getUserContributions, then the DataError keeps the exception`() =
        runTest {
            // Given
            val failure = IllegalStateException("No user in the contribution response")
            coEvery { gitHubService.queryUserContribution(any(), any(), any()) } throws failure

            // When
            val result = dataSource.getUserContributions(user, listOf(DateRange(now.minusDays(1), now)))

            // Then
            assertSame(failure, ((result as Failed<DataError>).value).throwable)
        }
}
