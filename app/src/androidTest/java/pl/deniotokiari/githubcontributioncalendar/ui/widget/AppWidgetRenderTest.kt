package pl.deniotokiari.githubcontributioncalendar.ui.widget

import android.os.Build
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import pl.deniotokiari.githubcontributioncalendar.R
import pl.deniotokiari.githubcontributioncalendar.data.model.Contributions
import pl.deniotokiari.githubcontributioncalendar.testutil.Fixtures
import pl.deniotokiari.githubcontributioncalendar.testutil.RenderedWidget
import pl.deniotokiari.githubcontributioncalendar.testutil.ScenarioSeeder
import pl.deniotokiari.githubcontributioncalendar.testutil.TestWidgets
import pl.deniotokiari.githubcontributioncalendar.testutil.renderWidget
import pl.deniotokiari.githubcontributioncalendar.testutil.renderWidgetSession

@RunWith(AndroidJUnit4::class)
class AppWidgetRenderTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val seeder = ScenarioSeeder(context)

    // Fixtures.COLORS: 7 days, 2 of them at level 0.
    private val summary = context.getString(R.string.widget_blocks_summary, Fixtures.USER_WITH_DATA, 5, 7)

    @Test
    fun withDataRendersBlocks() =
        runBlocking {
            seeder.widget(Fixtures.USER_WITH_DATA, TestWidgets.WITH_DATA, Contributions(Fixtures.COLORS))

            val rendered = renderWidget(TestWidgets.WITH_DATA)

            assertNotErrorLayout(rendered)
            assertTrue(rendered.hasContentDescription(summary))
        }

    @Test
    fun emptyContributionsShowNoData() =
        runBlocking {
            seeder.widget(Fixtures.USER_EMPTY, TestWidgets.EMPTY, Contributions(emptyList()))

            val rendered = renderWidget(TestWidgets.EMPTY)

            assertNotErrorLayout(rendered)
            assertTrue(rendered.hasText(context.getString(R.string.no_data_for, Fixtures.USER_EMPTY)))
        }

    @Test
    fun missingContributionsShowRetry() =
        runBlocking {
            seeder.widget(Fixtures.USER_FAILING, TestWidgets.FAILING, null)

            val rendered = renderWidget(TestWidgets.FAILING)

            assertNotErrorLayout(rendered)
            assertTrue(rendered.hasText(context.getString(R.string.load_failed_retry, Fixtures.USER_FAILING)))
        }

    @Test
    fun unconfiguredWidgetAsksForSetUp() =
        runBlocking {
            val rendered = renderWidget(TestWidgets.UNCONFIGURED)

            assertNotErrorLayout(rendered)
            assertTrue(rendered.hasText(context.getString(R.string.widget_tap_to_set_up)))
        }

    @Test
    fun dataArrivingInALiveSessionReplacesLoading() =
        runBlocking {
            // The identity is set; config and contributions are not stored yet (setup still running).
            seeder.widget(Fixtures.USER_WITH_DATA, TestWidgets.SETTING_UP, contributions = null, configured = false)
            val renders = Channel<RenderedWidget>(Channel.UNLIMITED)
            val session = launch { renderWidgetSession(TestWidgets.SETTING_UP).collect { renders.send(it) } }

            try {
                val first = withTimeout(TIMEOUT_MS) { renders.receive() }
                assertTrue(first.hasProgressBar())

                // What SetUpWidgetUseCase does once the fetch finishes: write the stores, then update.
                seeder.widget(Fixtures.USER_WITH_DATA, TestWidgets.SETTING_UP, Contributions(Fixtures.COLORS))

                val rendered =
                    withTimeout(TIMEOUT_MS) {
                        var latest = renders.receive()
                        while (!latest.hasContentDescription(summary)) {
                            latest = renders.receive()
                        }
                        latest
                    }

                assertFalse(rendered.hasText(context.getString(R.string.widget_tap_to_set_up)))
            } finally {
                session.cancel()
            }
        }

    // All users share one DataStore: another user's write must not redraw this widget.
    @Test
    fun unrelatedDataStoreWriteDoesNotRerender() =
        runBlocking {
            seeder.widget(Fixtures.USER_WITH_DATA, TestWidgets.WITH_DATA, Contributions(Fixtures.COLORS))
            val renders = Channel<RenderedWidget>(Channel.UNLIMITED)
            val session = launch { renderWidgetSession(TestWidgets.WITH_DATA).collect { renders.send(it) } }

            try {
                val first = withTimeout(TIMEOUT_MS) { renders.receive() }
                assertTrue(first.hasContentDescription(summary))

                seeder.widget(
                    Fixtures.USER_EMPTY,
                    TestWidgets.EMPTY,
                    Contributions(Fixtures.COLORS),
                    configured = false,
                    identity = false,
                )
                delay(SETTLE_MS)

                assertTrue(renders.tryReceive().isFailure)
            } finally {
                session.cancel()
            }
        }

    @Test
    fun identityWithoutConfigShowsLoading() =
        runBlocking {
            seeder.widget(Fixtures.USER_WITH_DATA, TestWidgets.LOADING, contributions = null, configured = false)

            val rendered = renderWidget(TestWidgets.LOADING)

            assertNotErrorLayout(rendered)
            assertTrue(rendered.hasProgressBar())
        }

    @Test
    fun tinyWidgetShowsTooSmallNotErrorLayout() =
        runBlocking {
            seeder.widget(Fixtures.USER_WITH_DATA, TestWidgets.WITH_DATA, Contributions(Fixtures.COLORS))

            val rendered = renderWidget(TestWidgets.WITH_DATA, size = DpSize(10.dp, 10.dp))

            // Defensive: the too-small text is the same string as the error layout's.
            assertNotErrorLayout(rendered)
            assertTrue(rendered.hasText(context.getString(R.string.widget_error)))
        }

    @Test
    fun lightModeDrawsTheApiColors() =
        runBlocking {
            seeder.widget(Fixtures.USER_WITH_DATA, TestWidgets.WITH_DATA, Contributions(Fixtures.COLORS))

            val colors = renderWidget(TestWidgets.WITH_DATA, night = false).imageRgbColors()

            assertTrue(
                "expected light levels, got ${colors.hex()}",
                colors.isNotEmpty() && colors.all { it in LIGHT_LEVELS },
            )
        }

    @Test
    fun nightModeDrawsTheDarkLevels() =
        runBlocking {
            seeder.widget(Fixtures.USER_WITH_DATA, TestWidgets.WITH_DATA, Contributions(Fixtures.COLORS))

            val colors = renderWidget(TestWidgets.WITH_DATA, night = true).imageRgbColors()

            assertTrue(
                "expected dark levels, got ${colors.hex()}",
                colors.isNotEmpty() && colors.all { it in DARK_LEVELS },
            )
        }

    // The system theme can change after the last render, and nothing re-renders the widget then
    // (issue #164): the host has to pick the palette by its own night mode.
    @Test
    fun hostSwitchedToNightShowsTheDarkLevelsWithoutARerender() =
        runBlocking {
            assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            seeder.widget(Fixtures.USER_WITH_DATA, TestWidgets.WITH_DATA, Contributions(Fixtures.COLORS))

            val colors = renderWidget(TestWidgets.WITH_DATA, night = false, hostNight = true).imageRgbColors()

            assertTrue(
                "expected dark levels, got ${colors.hex()}",
                colors.isNotEmpty() && colors.all { it in DARK_LEVELS },
            )
        }

    @Test
    fun hostSwitchedToLightShowsTheApiColorsWithoutARerender() =
        runBlocking {
            assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            seeder.widget(Fixtures.USER_WITH_DATA, TestWidgets.WITH_DATA, Contributions(Fixtures.COLORS))

            val colors = renderWidget(TestWidgets.WITH_DATA, night = true, hostNight = false).imageRgbColors()

            assertTrue(
                "expected light levels, got ${colors.hex()}",
                colors.isNotEmpty() && colors.all { it in LIGHT_LEVELS },
            )
        }

    private fun Set<Int>.hex() = joinToString { "#%06x".format(it) }

    private fun assertNotErrorLayout(rendered: RenderedWidget) {
        assertNotEquals(R.layout.widget_error, rendered.layoutId)
    }

    private companion object {
        const val TIMEOUT_MS = 10_000L
        const val SETTLE_MS = 2_000L
        val LIGHT_LEVELS = setOf(0xebedf0, 0x9be9a8, 0x40c463, 0x30a14e, 0x216e39)
        val DARK_LEVELS = setOf(0x161b22, 0x0e4429, 0x006d32, 0x26a641, 0x39d353)
    }
}
