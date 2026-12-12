package pl.deniotokiari.githubcontributioncalendar.testutil

import androidx.annotation.StringRes
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import pl.deniotokiari.githubcontributioncalendar.R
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

/** The content description a user's contribution grid gets for [colors] (API hex strings). */
fun blocksDescription(
    user: String,
    colors: List<String>,
): String =
    InstrumentationRegistry
        .getInstrumentation()
        .targetContext.resources
        .getQuantityString(
            R.plurals.blocks_description_for,
            colors.size,
            user,
            colors.count { !it.equals("#ebedf0", ignoreCase = true) },
            colors.size,
        )
