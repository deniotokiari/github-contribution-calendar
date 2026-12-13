package pl.deniotokiari.githubcontributioncalendar.ui.screen

import android.app.Activity
import android.app.Instrumentation
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.provider.Settings
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.espresso.intent.rule.IntentsRule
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
        // The battery optimization prompt is answered right away. Only that intent: a catch-all stub
        // would also swallow launchActivityForResult's bootstrap activity.
        intending(
            hasAction(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS),
        ).respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, null))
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
        scenario = ActivityScenario.launchActivityForResult(intent)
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
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val intent =
            Intent(instrumentation.targetContext, AppWidgetConfigurationActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        // ActivityScenario waits for RESUMED, which an activity that finishes in onCreate never reaches.
        val activity = instrumentation.startActivitySync(intent)

        instrumentation.waitForIdleSync()

        assertTrue(activity.isFinishing)
        assertTrue(
            Intents.getIntents().none { it.action == Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS },
        )
        compose.onNodeWithText(str(R.string.username)).assertDoesNotExist()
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

    @Test
    fun recreationDoesNotRelaunchTheBatteryPrompt() {
        launch(TestWidgets.EMPTY)

        fun promptCount() =
            Intents.getIntents().count { it.action == Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS }

        val before = promptCount()

        scenario!!.recreate()

        compose.waitForText(str(R.string.username))
        assertEquals(before, promptCount())
    }

    @Test
    fun disabledOkSaysAUsernameIsNeeded() {
        launch(TestWidgets.EMPTY)

        compose
            .onNodeWithText(str(android.R.string.ok))
            .assertIsNotEnabled()
            .assert(
                SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, str(R.string.enter_username_first)),
            )
    }

    @Test
    fun typingAUsernameEnablesOkAndDropsTheHint() {
        launch(TestWidgets.EMPTY)

        compose.onNode(hasSetTextAction()).performTextInput("octocat")

        compose
            .onNodeWithText(str(android.R.string.ok))
            .assertIsEnabled()
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
    }

    @Test
    fun keyboardDoneSubmitsTheUsername() {
        launch(TestWidgets.EMPTY)

        compose.onNode(hasSetTextAction()).performTextInput("octocat")
        compose.onNode(hasSetTextAction()).performImeAction()

        assertEquals(Activity.RESULT_OK, scenario!!.result.resultCode)
    }

    @Test
    fun actionsHaveAtLeast48dpTouchTargets() {
        launch(TestWidgets.EMPTY)

        listOf(android.R.string.cancel, android.R.string.ok).forEach {
            compose
                .onNodeWithText(str(it))
                .assertHasClickAction()
                .assertTouchTargetIsAtLeast48dp()
        }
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
