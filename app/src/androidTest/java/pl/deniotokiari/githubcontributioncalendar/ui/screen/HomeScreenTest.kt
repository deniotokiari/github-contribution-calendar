package pl.deniotokiari.githubcontributioncalendar.ui.screen

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.deniotokiari.githubcontributioncalendar.R
import pl.deniotokiari.githubcontributioncalendar.data.model.Contributions
import pl.deniotokiari.githubcontributioncalendar.testutil.Fixtures
import pl.deniotokiari.githubcontributioncalendar.testutil.ScenarioSeeder
import pl.deniotokiari.githubcontributioncalendar.testutil.TestWidgets
import pl.deniotokiari.githubcontributioncalendar.testutil.blocksDescription
import pl.deniotokiari.githubcontributioncalendar.testutil.launchMainActivity
import pl.deniotokiari.githubcontributioncalendar.testutil.str
import pl.deniotokiari.githubcontributioncalendar.testutil.waitForText
import pl.deniotokiari.githubcontributioncalendar.ui.activity.MainActivity

@RunWith(AndroidJUnit4::class)
class HomeScreenTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private var scenario: ActivityScenario<MainActivity>? = null

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @After
    fun tearDown() {
        scenario?.close()
    }

    private fun launch() {
        scenario = launchMainActivity()
    }

    private fun seedUserWithData() =
        runBlocking {
            ScenarioSeeder(context)
                .widget(Fixtures.USER_WITH_DATA, TestWidgets.WITH_DATA, Contributions(Fixtures.COLORS))
        }

    private fun waitForUserOnHome(name: String) {
        compose.waitForText(name)
    }

    private fun openUserScreen() {
        seedUserWithData()
        launch()
        waitForUserOnHome(Fixtures.USER_WITH_DATA)
        compose.onAllNodesWithText(Fixtures.USER_WITH_DATA)[0].performClick()
        compose.waitForText(str(R.string.block_size))
    }

    private fun assertBackOnHomeListingUser() {
        compose.waitForText(str(R.string.app_name))
        compose.onNodeWithText(str(R.string.app_name)).assertIsDisplayed()
        waitForUserOnHome(Fixtures.USER_WITH_DATA)
        compose.onAllNodesWithText(Fixtures.USER_WITH_DATA)[0].assertIsDisplayed()
    }

    private fun assertUserScreenShown() {
        compose.onAllNodesWithText(Fixtures.USER_WITH_DATA)[0].assertIsDisplayed()
        compose.onNodeWithText(str(R.string.block_size)).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.padding)).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.opacity)).assertIsDisplayed()
    }

    private fun waitForGrid() {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose
                .onAllNodesWithContentDescription(blocksDescription(Fixtures.USER_WITH_DATA, Fixtures.COLORS))
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    @Test
    fun emptyHomeShowsAddWidget() {
        launch()
        compose.waitForText(str(R.string.add_widget))
        compose.onNodeWithText(str(R.string.add_widget)).assertIsDisplayed()
    }

    @Test
    fun emptyHomeAddWidgetIsAButton() {
        launch()
        compose.waitForText(str(R.string.add_widget))
        compose.onNodeWithText(str(R.string.add_widget)).assertHasClickAction()
    }

    @Test
    fun usernameLabelSitsAboveItsGrid() {
        seedUserWithData()
        launch()
        waitForUserOnHome(Fixtures.USER_WITH_DATA)
        waitForGrid()
        val label = compose.onNodeWithText(Fixtures.USER_WITH_DATA, useUnmergedTree = true).getBoundsInRoot()
        val grid =
            compose
                .onNodeWithContentDescription(
                    blocksDescription(Fixtures.USER_WITH_DATA, Fixtures.COLORS),
                    useUnmergedTree = true,
                ).getBoundsInRoot()
        assertTrue("label bottom ${label.bottom} must be above grid top ${grid.top}", label.bottom <= grid.top)
    }

    @Test
    fun tappingTheGridOpensUserScreen() {
        seedUserWithData()
        launch()
        waitForUserOnHome(Fixtures.USER_WITH_DATA)
        waitForGrid()
        compose.onNodeWithContentDescription(blocksDescription(Fixtures.USER_WITH_DATA, Fixtures.COLORS)).performClick()
        compose.waitForText(str(R.string.block_size))
        assertUserScreenShown()
    }

    @Test
    fun homeListsEverySeededWidget() {
        runBlocking {
            val seeder = ScenarioSeeder(context)
            seeder.widget(Fixtures.USER_WITH_DATA, TestWidgets.WITH_DATA, Contributions(Fixtures.COLORS))
            seeder.widget(Fixtures.USER_EMPTY, TestWidgets.EMPTY, Contributions(emptyList()))
        }
        launch()
        waitForUserOnHome(Fixtures.USER_WITH_DATA)
        waitForUserOnHome(Fixtures.USER_EMPTY)
        compose.onAllNodesWithText(Fixtures.USER_WITH_DATA)[0].assertIsDisplayed()
        compose.onAllNodesWithText(Fixtures.USER_EMPTY)[0].assertIsDisplayed()
    }

    @Test
    fun homeShowsNoDataMessageForUserWithoutContributions() {
        runBlocking {
            ScenarioSeeder(context)
                .widget(Fixtures.USER_EMPTY, TestWidgets.EMPTY, Contributions(emptyList()))
        }
        launch()
        waitForUserOnHome(Fixtures.USER_EMPTY)
        compose.waitForText(str(R.string.no_data_for, Fixtures.USER_EMPTY))
        compose.onAllNodesWithText(Fixtures.USER_EMPTY)[0].assertIsDisplayed()
        compose.onNodeWithText(str(R.string.no_data_for, Fixtures.USER_EMPTY)).assertIsDisplayed()
    }

    @Test
    fun tappingAWidgetOpensUserScreenAndBackReturns() {
        openUserScreen()
        assertUserScreenShown()
        compose.onNodeWithContentDescription(str(R.string.back_button_description)).performClick()
        assertBackOnHomeListingUser()
    }

    @Test
    fun systemBackFromUserScreenReturnsHome() {
        openUserScreen()
        assertUserScreenShown()
        Espresso.pressBack()
        assertBackOnHomeListingUser()
    }

    @Test
    fun topBarTitleIsAHeading() {
        launch()
        compose.waitForText(str(R.string.app_name))
        compose.onNodeWithText(str(R.string.app_name)).assert(isHeading())
    }

    @Test
    fun topBarActionsAreLabeledAndAtLeast48dp() {
        launch()
        compose.waitForText(str(R.string.add_widget))
        listOf(R.string.about_button_description, R.string.add_widget_button_description).forEach {
            compose
                .onNodeWithContentDescription(str(it))
                .assertHasClickAction()
                .assertTouchTargetIsAtLeast48dp()
        }
    }

    @Test
    fun emptyHomeAddWidgetButtonIsReadOnce() {
        launch()
        compose.waitForText(str(R.string.add_widget))
        val button = compose.onNodeWithText(str(R.string.add_widget)).fetchSemanticsNode()
        val descriptions = button.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
        assertEquals("the icon must not repeat the button text", emptyList<String>(), descriptions)
    }

    @Test
    fun widgetItemIsAButtonThatAnnouncesItsActionAndUser() {
        seedUserWithData()
        launch()
        waitForUserOnHome(Fixtures.USER_WITH_DATA)
        compose
            .onAllNodesWithText(Fixtures.USER_WITH_DATA)[0]
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assert(
                SemanticsMatcher("click label is open_widget_action") {
                    it.config.getOrElseNullable(SemanticsActions.OnClick) { null }?.label ==
                        str(R.string.open_widget_action)
                },
            )
    }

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
