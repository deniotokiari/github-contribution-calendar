package pl.deniotokiari.githubcontributioncalendar.data.repository

import androidx.glance.GlanceId
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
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
import pl.deniotokiari.githubcontributioncalendar.data.model.StoredWidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetId

class WidgetRepositoryTest {
    private val dataSource: WidgetDataSource = mockk()
    private val store: WidgetConfigurationDataStore = mockk()
    private val repository = WidgetRepository(dataSource, store)

    private val glanceId: GlanceId = mockk()
    private val octo = UserName("octo")
    private val widgetId = WidgetId(12)
    private val config = WidgetConfiguration(Padding(1), Opacity(120), BlockSize(30))

    @Test
    fun `given a widget id, when getGlanceId, then the data source answer is returned`() =
        runTest {
            coEvery { dataSource.getGlanceId(widgetId) } returns Success(glanceId)

            assertEquals(Success(glanceId), repository.getGlanceId(widgetId))
        }

    @Test
    fun `given widgets are placed, when listing ids and user names, then the data source answers are returned`() =
        runTest {
            coEvery { dataSource.getAllGlanceIds() } returns Success(listOf(glanceId))
            coEvery { dataSource.getAllAppWidgetIds() } returns Success(listOf(widgetId))
            coEvery { dataSource.getUserName(glanceId) } returns Success(octo)

            assertEquals(Success(listOf(glanceId)), repository.getAllGlanceIds())
            assertEquals(Success(listOf(widgetId)), repository.getAllAppWidgetIds())
            assertEquals(Success(octo), repository.getUserName(glanceId))
        }

    @Test
    fun `given an identity, when setWidgetIdentity, then only the identity is delegated`() =
        runTest {
            coEvery { dataSource.setWidgetIdentity(glanceId, octo, widgetId) } returns Success(Unit)

            assertEquals(Success(Unit), repository.setWidgetIdentity(glanceId, octo, widgetId))
            coVerify { dataSource.setWidgetIdentity(glanceId, octo, widgetId) }
        }

    @Test
    fun `given a failing data source, when updateWidget and updateAllWidgets, then the DataError is passed through`() =
        runTest {
            val failure = IllegalStateException("render failed")
            coEvery { dataSource.updateWidget(glanceId) } returns Failed(DataError(failure))
            coEvery { dataSource.updateAllWidgets() } returns Failed(DataError(failure))

            assertSame(failure, (repository.updateWidget(glanceId) as Failed).value.throwable)
            assertSame(failure, (repository.updateAllWidgets() as Failed).value.throwable)
        }

    @Test
    fun `given stored configurations, when reading them, then the store flows are returned`() =
        runTest {
            val stored = StoredWidgetConfiguration(octo, widgetId, config)
            every { store.allConfigurations() } returns flowOf(Success(listOf(stored)))
            every { store.configuration(octo, widgetId) } returns flowOf(Success(config))

            assertEquals(Success(listOf(stored)), repository.allConfigurations().first())
            assertEquals(Success(config), repository.configuration(octo, widgetId).first())
        }

    @Test
    fun `given a configuration, when added and removed, then the store is written and not the widget state`() =
        runTest {
            coEvery { store.addConfiguration(octo, widgetId, config) } returns Success(Unit)
            coEvery { store.removeConfiguration(octo, widgetId) } returns Success(Unit)

            assertEquals(Success(Unit), repository.addConfiguration(octo, widgetId, config))
            assertEquals(Success(Unit), repository.removeConfiguration(octo, widgetId))
            coVerify { store.addConfiguration(octo, widgetId, config) }
            coVerify { store.removeConfiguration(octo, widgetId) }
        }

    @Test
    fun `given the store default, when defaultConfiguration, then it is returned`() {
        every { store.defaultConfiguration() } returns config

        assertEquals(config, repository.defaultConfiguration())
    }
}
