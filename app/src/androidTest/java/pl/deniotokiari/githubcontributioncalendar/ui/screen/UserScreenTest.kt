package pl.deniotokiari.githubcontributioncalendar.ui.screen

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.deniotokiari.githubcontributioncalendar.R
import pl.deniotokiari.githubcontributioncalendar.data.model.Contributions
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.testutil.Fixtures
import pl.deniotokiari.githubcontributioncalendar.testutil.ScenarioSeeder
import pl.deniotokiari.githubcontributioncalendar.testutil.TestWidgets
import pl.deniotokiari.githubcontributioncalendar.testutil.blocksDescription
import pl.deniotokiari.githubcontributioncalendar.testutil.launchMainActivity
import pl.deniotokiari.githubcontributioncalendar.testutil.str
import pl.deniotokiari.githubcontributioncalendar.testutil.waitForText
import pl.deniotokiari.githubcontributioncalendar.ui.activity.MainActivity

@RunWith(AndroidJUnit4::class)
class UserScreenTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private var scenario: ActivityScenario<MainActivity>? = null

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    /** Discrete sliders: a range with steps, unlike indeterminate spinners. */
    private val discreteSlider =
        SemanticsMatcher("discrete slider") { node ->
            node.config
                .getOrElseNullable(SemanticsProperties.ProgressBarRangeInfo) { null }
                ?.let { it.steps > 0 } == true
        }

    @Before
    fun openUserScreen() {
        runBlocking {
            ScenarioSeeder(context)
                .widget(Fixtures.USER_WITH_DATA, TestWidgets.WITH_DATA, Contributions(Fixtures.COLORS))
        }
        scenario = launchMainActivity()
        compose.waitForText(Fixtures.USER_WITH_DATA)
        compose.onAllNodesWithText(Fixtures.USER_WITH_DATA)[0].performClick()
        compose.waitForText(str(R.string.block_size))
    }

    @After
    fun tearDown() {
        scenario?.close()
    }

    @Test
    fun threeDiscreteSlidersWithOneStepPerValue() {
        val sliders = compose.onAllNodes(discreteSlider).fetchSemanticsNodes()
        val steps = sliders.map { it.config[SemanticsProperties.ProgressBarRangeInfo].steps }
        assertEquals(
            listOf(
                WidgetConfiguration.BLOCK_SIZE_MAX - WidgetConfiguration.BLOCK_SIZE_MIN - 1,
                WidgetConfiguration.PADDING_MAX - WidgetConfiguration.PADDING_MIN - 1,
                WidgetConfiguration.OPACITY_MAX - WidgetConfiguration.OPACITY_MIN - 1,
            ),
            steps,
        )
    }

    @Test
    fun eachLabelSitsAboveItsSlider() {
        val sliders = compose.onAllNodes(discreteSlider).fetchSemanticsNodes().map { it.boundsInRoot }
        val labels =
            listOf(R.string.block_size, R.string.padding, R.string.opacity).map {
                compose.onNodeWithText(str(it)).getBoundsInRoot()
            }
        labels.zip(sliders).forEach { (label, slider) ->
            assertTrue(
                "label bottom ${label.bottom} must be above slider top",
                label.bottom.value <= slider.top / density(),
            )
        }
    }

    @Test
    fun gridDescribesTheUserAndTheirActivity() {
        val description = blocksDescription(Fixtures.USER_WITH_DATA, Fixtures.COLORS)
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun slidersAnnounceTheirLabelAndWholeValue() {
        val defaults = WidgetConfiguration.default()
        val sliders = compose.onAllNodes(discreteSlider).fetchSemanticsNodes()
        assertEquals(
            listOf(str(R.string.block_size), str(R.string.padding), str(R.string.opacity)),
            sliders.map { it.config[SemanticsProperties.ContentDescription].single() },
        )
        assertEquals(
            listOf(defaults.blockSize.value, defaults.padding.value, defaults.opacity.value).map { it.toString() },
            sliders.map { it.config[SemanticsProperties.StateDescription] },
        )
    }

    @Test
    fun backButtonIsAtLeast48dp() {
        compose
            .onNodeWithContentDescription(str(R.string.back_button_description))
            .assertHasClickAction()
            .assertTouchTargetIsAtLeast48dp()
    }

    private fun density(): Float = context.resources.displayMetrics.density

    /** The touch target, which Material widens to 48dp around smaller visuals. */
    private fun SemanticsNodeInteraction.assertTouchTargetIsAtLeast48dp(): SemanticsNodeInteraction {
        val bounds = fetchSemanticsNode().touchBoundsInRoot
        val density =
            InstrumentationRegistry
                .getInstrumentation()
                .targetContext.resources.displayMetrics.density
        val min = 48f * density - 1f
        assertTrue(
            "touch target ${bounds.width}x${bounds.height}px, needs 48dp ($min px)",
            bounds.width >= min && bounds.height >= min,
        )
        return this
    }
}
