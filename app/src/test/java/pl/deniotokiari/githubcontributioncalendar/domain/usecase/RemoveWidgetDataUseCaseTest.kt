package pl.deniotokiari.githubcontributioncalendar.domain.usecase

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError
import pl.deniotokiari.githubcontributioncalendar.data.model.StoredWidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetId
import pl.deniotokiari.githubcontributioncalendar.data.repository.ContributionsRepository
import pl.deniotokiari.githubcontributioncalendar.data.repository.WidgetRepository
import pl.deniotokiari.githubcontributioncalendar.domain.model.WidgetIdentifiers

private val octo = UserName("octo")
private val octoWidget = WidgetIdentifiers(octo, WidgetId(12))
private val mona = UserName("mona")
private val config = WidgetConfiguration.default()

private fun failedWith(throwable: Throwable) = Failed(DataError(throwable))

class RemoveWidgetDataUseCaseTest {
    private val contributionsRepository: ContributionsRepository = mockk()
    private val store: WidgetRepository = mockk()
    private val useCase = RemoveWidgetDataUseCase(contributionsRepository, store)

    private val failure = IllegalStateException("step failed")

    init {
        coEvery { store.removeConfiguration(octo, WidgetId(12)) } returns Success(Unit)
        coEvery { contributionsRepository.removeContributions(octo) } returns Success(Unit)
        every { store.allConfigurations() } returns
            flowOf(Success(listOf(StoredWidgetConfiguration(mona, WidgetId(7), config))))
    }

    @Test
    fun `given the user's last widget, when invoked, then its configuration and then its user's contributions are removed`() =
        runTest {
            // When
            val result = useCase(octoWidget)

            // Then
            assertEquals(Success(Unit), result)
            coVerifyOrder {
                store.removeConfiguration(octo, WidgetId(12))
                contributionsRepository.removeContributions(octo)
            }
        }

    @Test
    fun `given another widget of the same user, when invoked, then the shared contributions are kept`() =
        runTest {
            // Given
            every { store.allConfigurations() } returns
                flowOf(Success(listOf(StoredWidgetConfiguration(octo, WidgetId(13), config))))

            // When
            val result = useCase(octoWidget)

            // Then
            assertEquals(Success(Unit), result)
            coVerify { store.removeConfiguration(octo, WidgetId(12)) }
            coVerify(exactly = 0) { contributionsRepository.removeContributions(any()) }
        }

    @Test
    fun `given the remaining configurations can't be read, when invoked, then contributions are kept and the error is returned`() =
        runTest {
            // Given
            every { store.allConfigurations() } returns flowOf(failedWith(failure))

            // When
            val result = useCase(octoWidget)

            // Then
            assertSame(failure, (result as Failed).value.throwable)
            coVerify(exactly = 0) { contributionsRepository.removeContributions(any()) }
        }

    @Test
    fun `given the configuration removal fails, when invoked, then contributions are kept and the error is returned`() =
        runTest {
            // Given
            coEvery { store.removeConfiguration(octo, WidgetId(12)) } returns failedWith(failure)

            // When
            val result = useCase(octoWidget)

            // Then
            assertSame(failure, (result as Failed).value.throwable)
            coVerify(exactly = 0) { contributionsRepository.removeContributions(any()) }
        }

    @Test
    fun `given the contributions removal fails, when invoked, then the error is returned`() =
        runTest {
            // Given
            coEvery { contributionsRepository.removeContributions(octo) } returns failedWith(failure)

            // When
            val result = useCase(octoWidget)

            // Then
            assertSame(failure, (result as Failed).value.throwable)
        }
}
