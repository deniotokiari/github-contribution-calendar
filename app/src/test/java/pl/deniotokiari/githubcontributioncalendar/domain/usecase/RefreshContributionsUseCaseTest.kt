package pl.deniotokiari.githubcontributioncalendar.domain.usecase

import androidx.glance.GlanceId
import io.mockk.coEvery
import io.mockk.coVerify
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
import pl.deniotokiari.githubcontributioncalendar.domain.model.Count

private val octo = UserName("octo")
private val mona = UserName("mona")
private val colors = Contributions(listOf("#a", "#b"))
private val noColors = Contributions(emptyList())
private val years = Year(1)

private fun failedWith(throwable: Throwable) = Failed(DataError(throwable))

class RefreshContributionsUseCaseTest {

    private val widgetDataSource: WidgetDataSource = mockk()
    private val appConfigurationRepository: AppConfigurationRepository = mockk()
    private val contributionsRepository: ContributionsRepository = mockk()
    private val useCase = RefreshContributionsUseCase(widgetDataSource, appConfigurationRepository, contributionsRepository)

    private val octoId: GlanceId = mockk()
    private val brokenId: GlanceId = mockk()
    private val monaId: GlanceId = mockk()
    private val failure = IllegalStateException("step failed")

    init {
        every { appConfigurationRepository.getYears() } returns Success(years)
        coEvery { widgetDataSource.updateWidget(any()) } returns Success(Unit)
    }

    @Test
    fun `given several widgets, when invoked, then each is refreshed and only widgets with colors are counted`() =
        runTest {
            // Given
            coEvery { widgetDataSource.getAllGlanceIds() } returns Success(listOf(octoId, brokenId, monaId))
            coEvery { widgetDataSource.getUserName(octoId) } returns Success(octo)
            coEvery { widgetDataSource.getUserName(brokenId) } returns failedWith(failure)
            coEvery { widgetDataSource.getUserName(monaId) } returns Success(mona)
            coEvery { contributionsRepository.updateContributions(octo, years) } returns Success(colors)
            coEvery { contributionsRepository.updateContributions(mona, years) } returns Success(noColors)
            coEvery { widgetDataSource.updateContributions(any(), any()) } returns Success(Unit)

            // When
            val result = useCase(null)

            // Then
            assertEquals(Success(Count(1)), result)
            coVerify { widgetDataSource.updateContributions(octoId, colors) }
            coVerify(exactly = 0) { widgetDataSource.updateContributions(monaId, any()) }
            coVerify(exactly = 0) { widgetDataSource.updateContributions(brokenId, any()) }
            coVerify { widgetDataSource.updateWidget(octoId) }
        }

    @Test
    fun `given one widget's fetch fails, when invoked, then the other widgets are still refreshed`() = runTest {
        // Given
        coEvery { widgetDataSource.getAllGlanceIds() } returns Success(listOf(octoId, monaId))
        coEvery { widgetDataSource.getUserName(octoId) } returns Success(octo)
        coEvery { widgetDataSource.getUserName(monaId) } returns Success(mona)
        coEvery { contributionsRepository.updateContributions(octo, years) } returns failedWith(failure)
        coEvery { contributionsRepository.updateContributions(mona, years) } returns Success(colors)
        coEvery { widgetDataSource.updateContributions(monaId, colors) } returns Success(Unit)

        // When
        val result = useCase(null)

        // Then
        assertEquals(Success(Count(1)), result)
        coVerify(exactly = 0) { widgetDataSource.updateContributions(octoId, any()) }
    }

    @Test
    fun `given every widget's fetch fails, when invoked, then the error is returned so the worker can retry`() =
        runTest {
            // Given
            coEvery { widgetDataSource.getAllGlanceIds() } returns Success(listOf(octoId, monaId))
            coEvery { widgetDataSource.getUserName(octoId) } returns Success(octo)
            coEvery { widgetDataSource.getUserName(monaId) } returns Success(mona)
            coEvery { contributionsRepository.updateContributions(any(), years) } returns failedWith(failure)

            // When
            val result = useCase(null)

            // Then
            assertSame(failure, (result as Failed).value.throwable)
        }

    @Test
    fun `given a widget without a user name only, when invoked, then it is not treated as a failure`() = runTest {
        // Given
        coEvery { widgetDataSource.getAllGlanceIds() } returns Success(listOf(brokenId))
        coEvery { widgetDataSource.getUserName(brokenId) } returns failedWith(failure)

        // When
        val result = useCase(null)

        // Then
        assertEquals(Success(Count(0)), result)
    }

    @Test
    fun `given no widgets, when invoked, then the count is zero`() = runTest {
        // Given
        coEvery { widgetDataSource.getAllGlanceIds() } returns Success(emptyList())

        // When
        val result = useCase(null)

        // Then
        assertEquals(Success(Count(0)), result)
    }

    @Test
    fun `given the glance ids can't be read, when invoked, then nothing is refreshed and the error is returned`() =
        runTest {
            // Given
            coEvery { widgetDataSource.getAllGlanceIds() } returns failedWith(failure)

            // When
            val result = useCase(null)

            // Then
            assertSame(failure, (result as Failed).value.throwable)
        }

    @Test
    fun `given the years can't be read, when invoked, then nothing is refreshed and the error is returned`() = runTest {
        // Given
        coEvery { widgetDataSource.getAllGlanceIds() } returns Success(listOf(octoId))
        every { appConfigurationRepository.getYears() } returns failedWith(failure)

        // When
        val result = useCase(null)

        // Then
        assertSame(failure, (result as Failed).value.throwable)
        coVerify(exactly = 0) { widgetDataSource.getUserName(any()) }
    }

    @Test
    fun `given the widget re-render fails for every widget, when invoked, then the error is returned`() = runTest {
        // Given
        coEvery { widgetDataSource.getAllGlanceIds() } returns Success(listOf(octoId))
        coEvery { widgetDataSource.getUserName(octoId) } returns Success(octo)
        coEvery { contributionsRepository.updateContributions(octo, years) } returns Success(colors)
        coEvery { widgetDataSource.updateContributions(octoId, colors) } returns Success(Unit)
        coEvery { widgetDataSource.updateWidget(octoId) } returns failedWith(failure)

        // When
        val result = useCase(null)

        // Then
        assertSame(failure, (result as Failed).value.throwable)
    }

    @Test
    fun `given three widgets of two users, when invoked, then contributions are fetched once per user`() = runTest {
        // Given
        val octoId2: GlanceId = mockk()
        coEvery { widgetDataSource.getAllGlanceIds() } returns Success(listOf(octoId, monaId, octoId2))
        coEvery { widgetDataSource.getUserName(octoId) } returns Success(octo)
        coEvery { widgetDataSource.getUserName(monaId) } returns Success(mona)
        coEvery { widgetDataSource.getUserName(octoId2) } returns Success(octo)
        coEvery { contributionsRepository.updateContributions(any(), years) } returns Success(colors)
        coEvery { widgetDataSource.updateContributions(any(), any()) } returns Success(Unit)

        // When
        val result = useCase(null)

        // Then
        assertEquals(Success(Count(3)), result)
        coVerify(exactly = 1) { contributionsRepository.updateContributions(octo, years) }
        coVerify(exactly = 1) { contributionsRepository.updateContributions(mona, years) }
        coVerify { widgetDataSource.updateContributions(octoId, colors) }
        coVerify { widgetDataSource.updateContributions(octoId2, colors) }
        coVerify { widgetDataSource.updateContributions(monaId, colors) }
    }

    @Test
    fun `given a set of users, when invoked, then only their widgets are refreshed`() = runTest {
        // Given
        coEvery { widgetDataSource.getAllGlanceIds() } returns Success(listOf(octoId, monaId))
        coEvery { widgetDataSource.getUserName(octoId) } returns Success(octo)
        coEvery { widgetDataSource.getUserName(monaId) } returns Success(mona)
        coEvery { contributionsRepository.updateContributions(octo, years) } returns Success(colors)
        coEvery { widgetDataSource.updateContributions(any(), any()) } returns Success(Unit)

        // When
        val result = useCase(setOf(octo))

        // Then
        assertEquals(Success(Count(1)), result)
        coVerify(exactly = 0) { contributionsRepository.updateContributions(mona, any()) }
        coVerify(exactly = 0) { widgetDataSource.updateWidget(monaId) }
    }
}
