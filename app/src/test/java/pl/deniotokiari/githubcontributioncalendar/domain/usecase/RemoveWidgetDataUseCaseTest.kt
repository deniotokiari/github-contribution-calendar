package pl.deniotokiari.githubcontributioncalendar.domain.usecase

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.data.datasource.WidgetConfigurationDataStore
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetId
import pl.deniotokiari.githubcontributioncalendar.data.repository.ContributionsRepository
import pl.deniotokiari.githubcontributioncalendar.domain.model.WidgetIdentifiers

private val octo = UserName("octo")
private val octoWidget = WidgetIdentifiers(octo, WidgetId(12))
private fun failedWith(throwable: Throwable) = Failed(DataError(throwable))

class RemoveWidgetDataUseCaseTest {

    private val contributionsRepository: ContributionsRepository = mockk()
    private val store: WidgetConfigurationDataStore = mockk()
    private val useCase = RemoveWidgetDataUseCase(contributionsRepository, store)

    private val failure = IllegalStateException("step failed")

    init {
        coEvery { store.removeConfiguration(octo, WidgetId(12)) } returns Success(Unit)
        coEvery { contributionsRepository.removeContributions(octo) } returns Success(Unit)
    }

    @Test
    fun `given a widget, when invoked, then its configuration and then its user's contributions are removed`() =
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
    fun `given another widget of the same user, when invoked, then the shared contributions are still removed`() =
        runTest {
            // BUG #23: contributions are per user, not per widget, and the use case never checks
            // for other widgets of that user. Expect removeContributions not called once fixed.

            // Given: a second widget, octo:13, is still installed.

            // When
            useCase(octoWidget)

            // Then
            coVerify(exactly = 1) { contributionsRepository.removeContributions(octo) }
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
    fun `given the contributions removal fails, when invoked, then the error is returned`() = runTest {
        // Given
        coEvery { contributionsRepository.removeContributions(octo) } returns failedWith(failure)

        // When
        val result = useCase(octoWidget)

        // Then
        assertSame(failure, (result as Failed).value.throwable)
    }
}
