package pl.deniotokiari.githubcontributioncalendar.data.datasource

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.preferencesOf
import androidx.glance.GlanceId
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.runs
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.data.model.BlockSize
import pl.deniotokiari.githubcontributioncalendar.data.model.Contributions
import pl.deniotokiari.githubcontributioncalendar.data.model.Opacity
import pl.deniotokiari.githubcontributioncalendar.data.model.Padding
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetId
import pl.deniotokiari.githubcontributioncalendar.ui.widget.AppWidget

class WidgetDataSourceTest {

    private val context: Context = mockk()
    private val glanceIdProvider: GlanceIdProvider = mockk()
    private val widget: AppWidget = mockk()
    private val dataSource = WidgetDataSource(context, glanceIdProvider, widget)

    private val firstId: GlanceId = mockk()
    private val secondId: GlanceId = mockk()
    private val config = WidgetConfiguration(Padding(1), Opacity(120), BlockSize(30))

    @Before
    fun setUp() {
        mockkStatic(GLANCE_STATE_KT, GLANCE_APP_WIDGET_KT)
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun `given a widget whose state holds the widget id, when getGlanceId, then its glance id is returned`() = runTest {
        // Given
        givenGlanceIds(firstId, secondId)
        givenState(firstId, preferencesOf(AppWidget.WIDGET_ID_KEY to 7))
        givenState(secondId, preferencesOf(AppWidget.WIDGET_ID_KEY to 12))

        // When
        val result = dataSource.getGlanceId(WidgetId(12))

        // Then
        assertEquals(Success(secondId), result)
        verify(exactly = 0) { glanceIdProvider.getGlanceIdBy(any()) }
    }

    @Test
    fun `given no widget state holds the widget id, when getGlanceId, then it falls back to the app widget id`() = runTest {
        // Given
        val fallback: GlanceId = mockk()
        givenGlanceIds(firstId)
        givenState(firstId, preferencesOf())
        every { glanceIdProvider.getGlanceIdBy(12) } returns fallback

        // When
        val result = dataSource.getGlanceId(WidgetId(12))

        // Then
        assertEquals(Success(fallback), result)
    }

    @Test
    fun `given the glance id lookup fails, when getGlanceId or getAllGlanceIds, then the DataError keeps the exception`() =
        runTest {
            // Given
            val failure = IllegalStateException("no provider")
            coEvery { glanceIdProvider.getGlanceIds() } throws failure

            // When
            val single = dataSource.getGlanceId(WidgetId(12))
            val all = dataSource.getAllGlanceIds()

            // Then
            assertSame(failure, (single as Failed).value.throwable)
            assertSame(failure, (all as Failed).value.throwable)
        }

    @Test
    fun `given installed widgets, when getAllGlanceIds, then all glance ids are returned`() = runTest {
        // Given
        givenGlanceIds(firstId, secondId)

        // When
        val result = dataSource.getAllGlanceIds()

        // Then
        assertEquals(Success(listOf(firstId, secondId)), result)
    }

    @Test
    fun `given widget data, when setWidgetData, then user, id, config and colors are written to widget state`() =
        runTest {
            // Given
            val state = givenStateUpdatesApplyTo(firstId)

            // When
            val result = dataSource.setWidgetData(
                glanceId = firstId,
                userName = UserName("octo"),
                widgetId = WidgetId(12),
                widgetConfiguration = config,
                contributions = Contributions(listOf("#a", "#b")),
            )

            // Then
            assertEquals(Success(Unit), result)
            assertEquals(
                preferencesOf(
                    AppWidget.USER_NAME_KEY to "octo",
                    AppWidget.WIDGET_ID_KEY to 12,
                    AppWidget.CONFIG_KEY to "1:120:30",
                    AppWidget.COLORS_KEY to "#a,#b",
                ),
                state,
            )
        }

    @Test
    fun `given new contributions, when updateContributions, then only the colors key changes`() = runTest {
        // Given
        val state = givenStateUpdatesApplyTo(firstId, AppWidget.CONFIG_KEY to "1:120:30", AppWidget.COLORS_KEY to "#a")

        // When
        val result = dataSource.updateContributions(firstId, Contributions(listOf("#b", "#c")))

        // Then
        assertEquals(Success(Unit), result)
        assertEquals(preferencesOf(AppWidget.CONFIG_KEY to "1:120:30", AppWidget.COLORS_KEY to "#b,#c"), state)
    }

    @Test
    fun `given a new configuration, when updateConfiguration, then only the config key changes`() = runTest {
        // Given
        val state = givenStateUpdatesApplyTo(firstId, AppWidget.CONFIG_KEY to "2:255:40", AppWidget.COLORS_KEY to "#a")

        // When
        val result = dataSource.updateConfiguration(firstId, config)

        // Then
        assertEquals(Success(Unit), result)
        assertEquals(preferencesOf(AppWidget.CONFIG_KEY to "1:120:30", AppWidget.COLORS_KEY to "#a"), state)
    }

    @Test
    fun `given the state write fails, when setWidgetData, then the DataError keeps the exception`() = runTest {
        // Given
        val failure = java.io.IOException("disk full")
        coEvery { updateAppWidgetState(context, firstId, any()) } throws failure

        // When
        val result = dataSource.setWidgetData(firstId, UserName("octo"), WidgetId(12), config, Contributions(listOf("#a")))

        // Then
        assertSame(failure, (result as Failed).value.throwable)
    }

    @Test
    fun `given a widget state with a user name, when getUserName, then it is returned`() = runTest {
        // Given
        givenState(firstId, preferencesOf(AppWidget.USER_NAME_KEY to "octo"))

        // When
        val result = dataSource.getUserName(firstId)

        // Then
        assertEquals(Success(UserName("octo")), result)
    }

    @Test
    fun `given a widget state without a user name, when getUserName, then a DataError is returned`() = runTest {
        // Given
        givenState(firstId, preferencesOf())

        // When
        val result = dataSource.getUserName(firstId)

        // Then
        assertTrue((result as Failed).value.throwable.message.orEmpty().startsWith("Null user name"))
    }

    @Test
    fun `given a glance id, when updateWidget, then that widget is re-rendered`() = runTest {
        // Given
        coEvery { widget.update(context, firstId) } just runs

        // When
        val result = dataSource.updateWidget(firstId)

        // Then
        assertEquals(Success(Unit), result)
        coVerify { widget.update(context, firstId) }
    }

    @Test
    fun `given installed widgets, when updateAllWidgets, then all are re-rendered`() = runTest {
        // Given
        coEvery { widget.updateAll(context) } just runs

        // When
        val result = dataSource.updateAllWidgets()

        // Then
        assertEquals(Success(Unit), result)
        coVerify { widget.updateAll(context) }
    }

    @Test
    fun `given rendering fails, when updateWidget or updateAllWidgets, then the DataError keeps the exception`() =
        runTest {
            // Given
            val failure = IllegalStateException("render failed")
            coEvery { widget.update(context, firstId) } throws failure
            coEvery { widget.updateAll(context) } throws failure

            // When
            val single = dataSource.updateWidget(firstId)
            val all = dataSource.updateAllWidgets()

            // Then
            assertSame(failure, (single as Failed).value.throwable)
            assertSame(failure, (all as Failed).value.throwable)
        }

    private fun givenGlanceIds(vararg ids: GlanceId) {
        coEvery { glanceIdProvider.getGlanceIds() } returns ids.toList()
    }

    private fun givenState(id: GlanceId, preferences: Preferences) {
        coEvery { widget.getAppWidgetState<Preferences>(context, id) } returns preferences
    }

    /** Applies every `updateAppWidgetState` on [id] to one mutable state, returned for assertions. */
    private fun givenStateUpdatesApplyTo(id: GlanceId, vararg initial: Preferences.Pair<*>): MutablePreferences {
        val state = mutablePreferencesOf(*initial)
        coEvery { updateAppWidgetState(context, id, any()) } coAnswers {
            thirdArg<suspend (MutablePreferences) -> Unit>().invoke(state)
        }
        return state
    }

    private companion object {
        const val GLANCE_STATE_KT = "androidx.glance.appwidget.state.GlanceAppWidgetStateKt"
        const val GLANCE_APP_WIDGET_KT = "androidx.glance.appwidget.GlanceAppWidgetKt"
    }
}
