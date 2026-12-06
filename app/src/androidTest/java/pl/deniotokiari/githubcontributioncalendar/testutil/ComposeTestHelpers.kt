package pl.deniotokiari.githubcontributioncalendar.testutil

import androidx.annotation.StringRes
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import pl.deniotokiari.githubcontributioncalendar.ui.activity.MainActivity

const val UI_TIMEOUT_MS = 15_000L

/** Waits until at least one node with [text] exists. */
fun ComposeTestRule.waitForText(
    text: String,
    timeoutMillis: Long = UI_TIMEOUT_MS,
) {
    waitUntil(timeoutMillis) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
}

/** A string from the app under test. */
fun str(
    @StringRes id: Int,
    vararg args: Any,
): String = InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

/** Launches [MainActivity]; the caller closes the scenario in teardown. */
fun launchMainActivity(): ActivityScenario<MainActivity> = ActivityScenario.launch(MainActivity::class.java)
