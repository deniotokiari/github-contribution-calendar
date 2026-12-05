package pl.deniotokiari.githubcontributioncalendar.domain.usecase

import androidx.glance.GlanceId
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.data.datasource.WidgetDataSource
import pl.deniotokiari.githubcontributioncalendar.data.model.Contributions
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.Year
import pl.deniotokiari.githubcontributioncalendar.data.repository.AppConfigurationRepository
import pl.deniotokiari.githubcontributioncalendar.data.repository.ContributionsRepository

private val octo = UserName("octo")
private val mona = UserName("mona")
private val colors = Contributions(listOf("#a", "#b"))
private val years = Year(1)

private fun failedWith(throwable: Throwable) = Failed(DataError(throwable))

class UpdateWidgetContributionUseCaseTest {

    private val widgetDataSource: WidgetDataSource = mockk()
    private val contributionsRepository: ContributionsRepository = mockk()
    private val appConfigurationRepository: AppConfigurationRepository = mockk()
    private val useCase = UpdateWidgetContributionUseCase(widgetDataSource, contributionsRepository, appConfigurationRepository)

    private val octoId: GlanceId = mockk()
    private val monaId: GlanceId = mockk()
    private val failure = IllegalStateException("step failed")

    init {
        every { appConfigurationRepository.getYears() } returns Success(years)
        coEvery { contributionsRepository.updateContributions(octo, years) } returns Success(colors)
        coEvery { widgetDataSource.getAllGlanceIds() } returns Success(listOf(octoId, monaId))
        coEvery { widgetDataSource.getUserName(octoId) } returns Success(octo)
        coEvery { widgetDataSource.getUserName(monaId) } returns Success(mona)
        coEvery { widgetDataSource.updateContributions(octoId, colors) } returns Success(Unit)
        coEvery { widgetDataSource.updateWidget(octoId) } returns Success(Unit)
    }

    @Test
    fun `given widgets of several users, when invoked for one user, then only that user's widgets are updated and re-rendered`() =
        runTest {
            // When
            val result = useCase(octo)

            // Then
            assertEquals(Success(Unit), result)
            coVerifyOrder {
                widgetDataSource.updateContributions(octoId, colors)
                widgetDataSource.updateWidget(octoId)
            }
            coVerify(exactly = 0) { widgetDataSource.updateContributions(monaId, any()) }
            coVerify(exactly = 0) { widgetDataSource.updateWidget(monaId) }
        }

    @Test
    fun `given the widget state write fails, when invoked, then the widget is not re-rendered`() = runTest {
        // Given
        coEvery { widgetDataSource.updateContributions(octoId, colors) } returns failedWith(failure)

        // When
        useCase(octo)

        // Then
        coVerify(exactly = 0) { widgetDataSource.updateWidget(any()) }
    }

    @Test
    fun `given the years can't be read, when invoked, then nothing is fetched and the error is returned`() = runTest {
        // Given
        every { appConfigurationRepository.getYears() } returns failedWith(failure)

        // When
        val result = useCase(octo)

        // Then
        assertSame(failure, (result as Failed).value.throwable)
        coVerify(exactly = 0) { contributionsRepository.updateContributions(any(), any()) }
    }

    @Test
    fun `given the fetch fails, when invoked, then no widget is touched and the error is returned`() = runTest {
        // Given
        coEvery { contributionsRepository.updateContributions(octo, years) } returns failedWith(failure)

        // When
        val result = useCase(octo)

        // Then
        assertSame(failure, (result as Failed).value.throwable)
        coVerify(exactly = 0) { widgetDataSource.getAllGlanceIds() }
    }

    @Test
    fun `given the glance ids can't be read, when invoked, then the error is returned`() = runTest {
        // Given
        coEvery { widgetDataSource.getAllGlanceIds() } returns failedWith(failure)

        // When
        val result = useCase(octo)

        // Then
        assertSame(failure, (result as Failed).value.throwable)
    }

    @Test
    fun `given the re-render fails, when invoked, then the error is returned`() = runTest {
        // Given
        coEvery { widgetDataSource.updateWidget(octoId) } returns failedWith(failure)

        // When
        val result = useCase(octo)

        // Then
        assertSame(failure, (result as Failed).value.throwable)
    }

    @Test
    fun `given the widget state write fails, when invoked, then the error is returned`() = runTest {
        // Given
        coEvery { widgetDataSource.updateContributions(octoId, colors) } returns failedWith(failure)

        // When
        val result = useCase(octo)

        // Then
        assertSame(failure, (result as Failed).value.throwable)
    }

    @Test
    fun `given one of the user's widgets fails, when invoked, then the other widgets are still updated`() = runTest {
        // Given
        val secondOctoId: GlanceId = mockk()
        coEvery { widgetDataSource.getAllGlanceIds() } returns Success(listOf(octoId, secondOctoId))
        coEvery { widgetDataSource.getUserName(secondOctoId) } returns Success(octo)
        coEvery { widgetDataSource.updateContributions(secondOctoId, colors) } returns Success(Unit)
        coEvery { widgetDataSource.updateWidget(secondOctoId) } returns Success(Unit)
        coEvery { widgetDataSource.updateWidget(octoId) } returns failedWith(failure)

        // When
        val result = useCase(octo)

        // Then
        assertSame(failure, (result as Failed).value.throwable)
        coVerify { widgetDataSource.updateContributions(secondOctoId, colors) }
        coVerify { widgetDataSource.updateWidget(secondOctoId) }
    }
}
