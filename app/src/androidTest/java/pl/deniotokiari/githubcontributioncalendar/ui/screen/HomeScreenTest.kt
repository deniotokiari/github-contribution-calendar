package pl.deniotokiari.githubcontributioncalendar.ui.screen

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.deniotokiari.githubcontributioncalendar.R
import pl.deniotokiari.githubcontributioncalendar.data.model.Contributions
import pl.deniotokiari.githubcontributioncalendar.testutil.Fixtures
import pl.deniotokiari.githubcontributioncalendar.testutil.ScenarioSeeder
import pl.deniotokiari.githubcontributioncalendar.testutil.TestWidgets
import pl.deniotokiari.githubcontributioncalendar.ui.activity.MainActivity

@RunWith(AndroidJUnit4::class)
class HomeScreenTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private var scenario: ActivityScenario<MainActivity>? = null

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun str(id: Int) = context.getString(id)

    @After
    fun tearDown() {
        scenario?.close()
    }

    private fun launch() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }

    private fun seedUserWithData() =
        runBlocking {
            ScenarioSeeder(context)
                .widget(Fixtures.USER_WITH_DATA, TestWidgets.WITH_DATA, Contributions(Fixtures.COLORS))
        }

    private fun waitForUserOnHome(name: String) {
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun openUserScreen() {
        seedUserWithData()
        launch()
        waitForUserOnHome(Fixtures.USER_WITH_DATA)
        compose.onAllNodesWithText(Fixtures.USER_WITH_DATA)[0].performClick()
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText(str(R.string.block_size)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun assertBackOnHomeListingUser() {
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText(str(R.string.app_name)).fetchSemanticsNodes().isNotEmpty()
        }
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

    @Test
    fun emptyHomeShowsAddWidget() {
        launch()
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText(str(R.string.add_widget)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(str(R.string.add_widget)).assertIsDisplayed()
    }

    @Test
    fun homeListsEverySeededWidget() {
        runBlocking {
            val seeder = ScenarioSeeder(context)
            seeder.widget(Fixtures.USER_WITH_DATA, TestWidgets.WITH_DATA, Contributions(Fixtures.COLORS))
            seeder.widget(Fixtures.USER_EMPTY, TestWidgets.EMPTY, Contributions(Fixtures.COLORS))
        }
        launch()
        waitForUserOnHome(Fixtures.USER_WITH_DATA)
        waitForUserOnHome(Fixtures.USER_EMPTY)
        compose.onAllNodesWithText(Fixtures.USER_WITH_DATA)[0].assertIsDisplayed()
        compose.onAllNodesWithText(Fixtures.USER_EMPTY)[0].assertIsDisplayed()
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
}
