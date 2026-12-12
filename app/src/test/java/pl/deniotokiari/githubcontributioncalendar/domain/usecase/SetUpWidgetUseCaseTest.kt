package pl.deniotokiari.githubcontributioncalendar.domain.usecase

import androidx.glance.GlanceId
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.data.model.BlockSize
import pl.deniotokiari.githubcontributioncalendar.data.model.Contributions
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError
import pl.deniotokiari.githubcontributioncalendar.data.model.Opacity
import pl.deniotokiari.githubcontributioncalendar.data.model.Padding
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetId
import pl.deniotokiari.githubcontributioncalendar.data.model.Year
import pl.deniotokiari.githubcontributioncalendar.data.repository.AppConfigurationRepository
import pl.deniotokiari.githubcontributioncalendar.data.repository.ContributionsRepository
import pl.deniotokiari.githubcontributioncalendar.data.repository.WidgetRepository
import pl.deniotokiari.githubcontributioncalendar.domain.model.DomainError
import pl.deniotokiari.githubcontributioncalendar.domain.model.WidgetIdentifiers

private val octo = UserName("octo")
private val octoWidget = WidgetIdentifiers(octo, WidgetId(12))
private val colors = Contributions(listOf("#a", "#b"))
private val config = WidgetConfiguration(Padding(1), Opacity(120), BlockSize(30))
private val years = Year(1)

private fun failedWith(throwable: Throwable) = Failed(DataError(throwable))

class SetUpWidgetUseCaseTest {
    private val store: WidgetRepository = mockk()
    private val contributionsRepository: ContributionsRepository = mockk()
    private val appConfigurationRepository: AppConfigurationRepository = mockk()
    private val removeWidgetData: RemoveWidgetDataUseCase = mockk()
    private val useCase = SetUpWidgetUseCase(store, contributionsRepository, appConfigurationRepository, removeWidgetData)
    private val oldUser = UserName("old")
    private val oldWidget = WidgetIdentifiers(oldUser, WidgetId(12))

    private val glanceId: GlanceId = mockk()
    private val default = WidgetConfiguration.default()
    private val failure = IllegalStateException("step failed")

    init {
        coEvery { store.getUserName(any()) } returns failedWith(IllegalStateException("no user yet"))
        coEvery { store.getGlanceId(WidgetId(12)) } returns Success(glanceId)
        every { appConfigurationRepository.getYears() } returns Success(years)
        coEvery { contributionsRepository.updateContributions(octo, years) } returns Success(colors)
        every { store.defaultConfiguration() } returns default
        coEvery { store.setWidgetIdentity(glanceId, octo, WidgetId(12)) } returns Success(Unit)
        coEvery { store.addConfiguration(octo, WidgetId(12), default) } returns Success(Unit)
        coEvery { store.updateWidget(glanceId) } returns Success(Unit)
    }

    @Test
    fun `given every step succeeds, when invoked, then contributions are fetched, stored with the default config and the widget re-rendered`() =
        runTest {
            // When
            val result = useCase(octoWidget)

            // Then
            assertEquals(Success(Unit), result)
            coVerifyOrder {
                store.getGlanceId(WidgetId(12))
                store.setWidgetIdentity(glanceId, octo, WidgetId(12))
                store.addConfiguration(octo, WidgetId(12), default)
                appConfigurationRepository.getYears()
                contributionsRepository.updateContributions(octo, years)
                store.updateWidget(glanceId)
            }
        }

    @Test
    fun `given the widget had another user, when invoked, then the old user data is removed before the new identity is written`() =
        runTest {
            // Given
            coEvery { store.getUserName(glanceId) } returns Success(oldUser)
            coEvery { removeWidgetData(oldWidget) } returns Success(Unit)

            // When
            val result = useCase(octoWidget)

            // Then
            assertEquals(Success(Unit), result)
            coVerifyOrder {
                removeWidgetData(oldWidget)
                store.setWidgetIdentity(glanceId, octo, WidgetId(12))
            }
        }

    @Test
    fun `given the widget had the same user, when invoked, then nothing is cleaned up`() =
        runTest {
            // Given
            coEvery { store.getUserName(glanceId) } returns Success(octo)

            // When
            val result = useCase(octoWidget)

            // Then
            assertEquals(Success(Unit), result)
            coVerify(exactly = 0) { removeWidgetData(any()) }
        }

    @Test
    fun `given the old user cleanup fails, when invoked, then nothing is written or fetched and the error is returned`() =
        runTest {
            // Given
            coEvery { store.getUserName(glanceId) } returns Success(oldUser)
            coEvery { removeWidgetData(oldWidget) } returns Failed(DomainError(failure))

            // When
            val result = useCase(octoWidget)

            // Then
            assertSame(failure, (result as Failed).value.throwable)
            coVerify(exactly = 0) { store.setWidgetIdentity(any(), any(), any()) }
            coVerify(exactly = 0) { contributionsRepository.updateContributions(any(), any()) }
        }

    @Test
    fun `given the glance id is not found, when invoked, then nothing is written or fetched and the error is returned`() =
        runTest {
            // Given
            coEvery { store.getGlanceId(WidgetId(12)) } returns failedWith(failure)

            // When
            val result = useCase(octoWidget)

            // Then
            assertSame(failure, (result as Failed).value.throwable)
            verify(exactly = 0) { appConfigurationRepository.getYears() }
            coVerify(exactly = 0) { store.setWidgetIdentity(any(), any(), any()) }
            coVerify(exactly = 0) { contributionsRepository.updateContributions(any(), any()) }
        }

    @Test
    fun `given the years can't be read, when invoked, then the user and config are kept and the error is returned`() =
        runTest {
            // Given
            every { appConfigurationRepository.getYears() } returns failedWith(failure)

            // When
            val result = useCase(octoWidget)

            // Then
            assertSame(failure, (result as Failed).value.throwable)
            coVerify { store.setWidgetIdentity(glanceId, octo, WidgetId(12)) }
            coVerify { store.addConfiguration(octo, WidgetId(12), default) }
            coVerify(exactly = 0) { contributionsRepository.updateContributions(any(), any()) }
            coVerify(exactly = 1) { store.updateWidget(glanceId) }
        }

    @Test
    fun `given the fetch fails, when invoked, then username, widget id and config stay written and the error is returned`() =
        runTest {
            // Given
            coEvery { contributionsRepository.updateContributions(octo, years) } returns failedWith(failure)

            // When
            val result = useCase(octoWidget)

            // Then
            assertSame(failure, (result as Failed).value.throwable)
            coVerify { store.setWidgetIdentity(glanceId, octo, WidgetId(12)) }
            coVerify { store.addConfiguration(octo, WidgetId(12), default) }
            coVerify(exactly = 1) { store.updateWidget(glanceId) }
        }

    @Test
    fun `given the widget state write fails, when invoked, then nothing else is stored, fetched or re-rendered`() =
        runTest {
            // Given
            coEvery { store.setWidgetIdentity(any(), any(), any()) } returns failedWith(failure)

            // When
            val result = useCase(octoWidget)

            // Then
            assertSame(failure, (result as Failed).value.throwable)
            coVerify(exactly = 0) { store.addConfiguration(any(), any(), any()) }
            coVerify(exactly = 0) { store.updateWidget(any()) }
            coVerify(exactly = 0) { contributionsRepository.updateContributions(any(), any()) }
        }

    @Test
    fun `given the config store write fails, when invoked, then the widget is not re-rendered or fetched`() =
        runTest {
            // Given
            coEvery { store.addConfiguration(any(), any(), any()) } returns failedWith(failure)

            // When
            val result = useCase(octoWidget)

            // Then
            assertSame(failure, (result as Failed).value.throwable)
            coVerify(exactly = 0) { store.updateWidget(any()) }
        }

    @Test
    fun `given the final re-render fails, when invoked, then the error is returned`() =
        runTest {
            // Given
            coEvery { store.updateWidget(glanceId) } returns failedWith(failure)

            // When
            val result = useCase(octoWidget)

            // Then
            assertSame(failure, (result as Failed).value.throwable)
        }
}
