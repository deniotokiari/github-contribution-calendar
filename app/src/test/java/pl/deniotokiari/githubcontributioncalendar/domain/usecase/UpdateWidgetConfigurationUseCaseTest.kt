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
import pl.deniotokiari.githubcontributioncalendar.data.datasource.WidgetConfigurationDataStore
import pl.deniotokiari.githubcontributioncalendar.data.datasource.WidgetDataSource
import pl.deniotokiari.githubcontributioncalendar.data.model.BlockSize
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError
import pl.deniotokiari.githubcontributioncalendar.data.model.Opacity
import pl.deniotokiari.githubcontributioncalendar.data.model.Padding
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetId
import pl.deniotokiari.githubcontributioncalendar.domain.model.WidgetIdentifiers

private val octo = UserName("octo")
private val octoWidget = WidgetIdentifiers(octo, WidgetId(12))
private val config = WidgetConfiguration(Padding(1), Opacity(120), BlockSize(30))
private fun failedWith(throwable: Throwable) = Failed(DataError(throwable))

class UpdateWidgetConfigurationUseCaseTest {

    private val widgetDataSource: WidgetDataSource = mockk()
    private val store: WidgetConfigurationDataStore = mockk()
    private val useCase = UpdateWidgetConfigurationUseCase(widgetDataSource, store)

    private val glanceId: GlanceId = mockk()
    private val params = UpdateWidgetConfigurationUseCase.Params(octoWidget, config)
    private val failure = IllegalStateException("step failed")

    init {
        coEvery { widgetDataSource.getGlanceId(WidgetId(12)) } returns Success(glanceId)
        coEvery { widgetDataSource.updateConfiguration(glanceId, config) } returns Success(Unit)
        coEvery { store.addConfiguration(octo, WidgetId(12), config) } returns Success(Unit)
        coEvery { widgetDataSource.updateWidget(glanceId) } returns Success(Unit)
    }

    @Test
    fun `given every step succeeds, when invoked, then widget state, config store and render are updated in order`() =
        runTest {
            // When
            val result = useCase(params)

            // Then
            assertEquals(Success(Unit), result)
            coVerifyOrder {
                widgetDataSource.updateConfiguration(glanceId, config)
                store.addConfiguration(octo, WidgetId(12), config)
                widgetDataSource.updateWidget(glanceId)
            }
        }

    @Test
    fun `given the glance id is not found, when invoked, then nothing is written`() = runTest {
        // Given
        coEvery { widgetDataSource.getGlanceId(WidgetId(12)) } returns failedWith(failure)

        // When
        val result = useCase(params)

        // Then
        assertSame(failure, (result as Failed).value.throwable)
        coVerify(exactly = 0) { widgetDataSource.updateConfiguration(any(), any()) }
        coVerify(exactly = 0) { store.addConfiguration(any(), any(), any()) }
    }

    @Test
    fun `given the widget state write fails, when invoked, then the config store is not written`() = runTest {
        // Given
        coEvery { widgetDataSource.updateConfiguration(glanceId, config) } returns failedWith(failure)

        // When
        val result = useCase(params)

        // Then
        assertSame(failure, (result as Failed).value.throwable)
        coVerify(exactly = 0) { store.addConfiguration(any(), any(), any()) }
    }

    @Test
    fun `given the config store write fails, when invoked, then the widget is not re-rendered`() = runTest {
        // Given
        coEvery { store.addConfiguration(octo, WidgetId(12), config) } returns failedWith(failure)

        // When
        val result = useCase(params)

        // Then
        assertSame(failure, (result as Failed).value.throwable)
        coVerify(exactly = 0) { widgetDataSource.updateWidget(any()) }
    }
}

