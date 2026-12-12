package pl.deniotokiari.githubcontributioncalendar.data.repository

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.data.datasource.GitHubLocalDataSource
import pl.deniotokiari.githubcontributioncalendar.data.datasource.GitHubRemoteDataSource
import pl.deniotokiari.githubcontributioncalendar.data.model.Contributions
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError
import pl.deniotokiari.githubcontributioncalendar.data.model.DateRange
import pl.deniotokiari.githubcontributioncalendar.data.model.UserContributions
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.Year
import java.time.LocalDateTime

class ContributionsRepositoryTest {
    private val remote: GitHubRemoteDataSource = mockk()
    private val local: GitHubLocalDataSource = mockk()
    private val repository = ContributionsRepository(remote, local)

    private val user = UserName("octo")
    private val ranges = listOf(DateRange(LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 12, 5, 0, 0)))
    private val contributions = Contributions(listOf("#a", "#b"))

    @Test
    fun `given the fetch returns colors, when updateContributions, then they are cached and returned`() =
        runTest {
            // Given
            every { remote.getDateRangesFor(Year(1), any()) } returns Success(ranges)
            coEvery { remote.getUserContributions(user, ranges) } returns Success(contributions)
            coEvery { local.addContributions(user, contributions) } returns Success(Unit)

            // When
            val result = repository.updateContributions(user, Year(1))

            // Then
            assertEquals(Success(contributions), result)
            coVerify { local.addContributions(user, contributions) }
        }

    @Test
    fun `given the fetch returns no colors, when updateContributions, then nothing is cached and empty is returned`() =
        runTest {
            // Given
            every { remote.getDateRangesFor(Year(1), any()) } returns Success(ranges)
            coEvery { remote.getUserContributions(user, ranges) } returns Success(Contributions(emptyList()))

            // When
            val result = repository.updateContributions(user, Year(1))

            // Then
            assertEquals(Success(Contributions(emptyList())), result)
            coVerify(exactly = 0) { local.addContributions(any(), any()) }
        }

    @Test
    fun `given the date ranges fail, when updateContributions, then nothing is fetched or cached`() =
        runTest {
            // Given
            val error = DataError(IllegalArgumentException("bad years"))
            every { remote.getDateRangesFor(Year(-1), any()) } returns Failed(error)

            // When
            val result = repository.updateContributions(user, Year(-1))

            // Then
            assertEquals(Failed(error), result)
            coVerify(exactly = 0) { remote.getUserContributions(any(), any()) }
            coVerify(exactly = 0) { local.addContributions(any(), any()) }
        }

    @Test
    fun `given the fetch fails, when updateContributions, then the error is returned and nothing is cached`() =
        runTest {
            // Given
            val error = DataError(java.io.IOException("offline"))
            every { remote.getDateRangesFor(Year(1), any()) } returns Success(ranges)
            coEvery { remote.getUserContributions(user, ranges) } returns Failed(error)

            // When
            val result = repository.updateContributions(user, Year(1))

            // Then
            assertEquals(Failed(error), result)
            coVerify(exactly = 0) { local.addContributions(any(), any()) }
        }

    @Test
    fun `given caching fails, when updateContributions, then the write error is returned`() =
        runTest {
            // Given
            val error = DataError(java.io.IOException("disk full"))
            every { remote.getDateRangesFor(Year(1), any()) } returns Success(ranges)
            coEvery { remote.getUserContributions(user, ranges) } returns Success(contributions)
            coEvery { local.addContributions(user, contributions) } returns Failed(error)

            // When
            val result = repository.updateContributions(user, Year(1))

            // Then
            assertEquals(Failed(error), result)
        }

    @Test
    fun `given the local cache, when reading or removing, then the calls go to the local data source`() =
        runTest {
            // Given
            val all = flowOf(Success(listOf(UserContributions(UserName("octo"), contributions))))
            val one = flowOf(Success(contributions))
            every { local.allContributions() } returns all
            every { local.contributions(user) } returns one
            coEvery { local.removeContributions(user) } returns Success(Unit)

            // Then
            assertSame(all, repository.allContributions())
            assertSame(one, repository.contributions(user))
            assertEquals(Success(Unit), repository.removeContributions(user))
        }
}
