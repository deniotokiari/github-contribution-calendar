package pl.deniotokiari.githubcontributioncalendar.ui.widget

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import pl.deniotokiari.githubcontributioncalendar.R
import pl.deniotokiari.githubcontributioncalendar.data.model.Contributions
import pl.deniotokiari.githubcontributioncalendar.testutil.Fixtures
import pl.deniotokiari.githubcontributioncalendar.testutil.RenderedWidget
import pl.deniotokiari.githubcontributioncalendar.testutil.ScenarioSeeder
import pl.deniotokiari.githubcontributioncalendar.testutil.TestWidgets
import pl.deniotokiari.githubcontributioncalendar.testutil.renderWidget

@RunWith(AndroidJUnit4::class)
class AppWidgetRenderTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val seeder = ScenarioSeeder(context)

    @Test
    fun withDataRendersBlocks() =
        runBlocking {
            seeder.widget(Fixtures.USER_WITH_DATA, TestWidgets.WITH_DATA, Contributions(Fixtures.COLORS))

            val rendered = renderWidget(TestWidgets.WITH_DATA)

            assertNotErrorLayout(rendered)
            assertTrue(rendered.hasContentDescription(context.getString(R.string.blocks_description)))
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

    private fun Set<Int>.hex() = joinToString { "#%06x".format(it) }

    private fun assertNotErrorLayout(rendered: RenderedWidget) {
        assertNotEquals(R.layout.widget_error, rendered.layoutId)
    }

    private companion object {
        val LIGHT_LEVELS = setOf(0xebedf0, 0x9be9a8, 0x40c463, 0x30a14e, 0x216e39)
        val DARK_LEVELS = setOf(0x161b22, 0x0e4429, 0x006d32, 0x26a641, 0x39d353)
    }
}
