package pl.deniotokiari.githubcontributioncalendar.ui.screen

import android.app.Activity
import android.app.Instrumentation
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.provider.Settings
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.isInternal
import androidx.test.espresso.intent.rule.IntentsRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.hamcrest.CoreMatchers.not
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.deniotokiari.githubcontributioncalendar.R
import pl.deniotokiari.githubcontributioncalendar.testutil.ScenarioSeeder
import pl.deniotokiari.githubcontributioncalendar.testutil.TestWidgets
import pl.deniotokiari.githubcontributioncalendar.testutil.str
import pl.deniotokiari.githubcontributioncalendar.testutil.waitForText
import pl.deniotokiari.githubcontributioncalendar.ui.activity.AppWidgetConfigurationActivity

@RunWith(AndroidJUnit4::class)
class AppWidgetConfigurationScreenTest {
    @get:Rule
    val intents = IntentsRule()

    @get:Rule
    val compose = createEmptyComposeRule()

    private var scenario: ActivityScenario<AppWidgetConfigurationActivity>? = null

    @Before
    fun setUp() {
        // The battery optimization prompt is answered right away.
        intending(not(isInternal())).respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, null))
    }

    @After
    fun tearDown() {
        scenario?.close()
    }

    private fun launch(widgetId: Int) {
        val intent =
            Intent(
                InstrumentationRegistry.getInstrumentation().targetContext,
                AppWidgetConfigurationActivity::class.java,
            ).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        scenario = ActivityScenario.launch(intent)
        compose.waitForText(str(R.string.username))
    }

    @Test
    fun reconfiguringAPlacedWidgetShowsItsUser() {
        runBlocking {
            ScenarioSeeder(InstrumentationRegistry.getInstrumentation().targetContext)
                .widget("octocat", TestWidgets.WITH_DATA, contributions = null)
        }

        launch(TestWidgets.WITH_DATA)

        compose.waitForText("octocat")
        compose.onNodeWithText("octocat").assertTextContains("octocat")
    }

    @Test
    fun newWidgetDialogDisablesOkUntilAUsernameIsTyped() {
        launch(TestWidgets.EMPTY)

        compose.onNodeWithText(str(android.R.string.ok)).assertIsNotEnabled()
    }

    @Test
    fun buttonsSitAtLeast16dpBelowTheUsernameField() {
        launch(TestWidgets.EMPTY)

        val field = compose.onNodeWithText(str(R.string.username)).getBoundsInRoot()
        val ok = compose.onNodeWithText(str(android.R.string.ok)).getBoundsInRoot()
        val gap = (ok.top - field.bottom).value
        assertTrue("gap between field and buttons is ${gap}dp", gap >= 16f)
    }

    @Test
    fun invalidWidgetIdFinishesWithoutBatteryPromptOrDialog() {
        val intent =
            Intent(
                InstrumentationRegistry.getInstrumentation().targetContext,
                AppWidgetConfigurationActivity::class.java,
            ).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val result = ActivityScenario.launchActivityForResult<AppWidgetConfigurationActivity>(intent)

        assertEquals(Activity.RESULT_CANCELED, result.result.resultCode)
        assertTrue(
            Intents.getIntents().none { it.action == Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS },
        )
        compose.onNodeWithText(str(R.string.username)).assertDoesNotExist()
        result.close()
    }

    @Test
    fun typedUsernameSurvivesRecreation() {
        launch(TestWidgets.EMPTY)

        compose.onNodeWithText(str(R.string.username)).performTextInput("typeduser")
        compose.waitForText("typeduser")

        scenario!!.recreate()

        compose.waitForText(str(R.string.username))
        compose.waitForText("typeduser")
    }
}
