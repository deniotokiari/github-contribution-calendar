package pl.deniotokiari.githubcontributioncalendar.ui.screen

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.intent.Intents.intended
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.espresso.intent.matcher.IntentMatchers.hasData
import androidx.test.espresso.intent.matcher.IntentMatchers.hasExtra
import androidx.test.espresso.intent.rule.IntentsRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.hamcrest.CoreMatchers.allOf
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.deniotokiari.githubcontributioncalendar.R
import pl.deniotokiari.githubcontributioncalendar.testutil.Fixtures
import pl.deniotokiari.githubcontributioncalendar.testutil.launchMainActivity
import pl.deniotokiari.githubcontributioncalendar.testutil.str
import pl.deniotokiari.githubcontributioncalendar.testutil.waitForText
import pl.deniotokiari.githubcontributioncalendar.ui.activity.MainActivity

@RunWith(AndroidJUnit4::class)
class AboutScreenTest {
    @get:Rule
    val intents = IntentsRule()

    @get:Rule
    val compose = createEmptyComposeRule()

    private var scenario: ActivityScenario<MainActivity>? = null

    @Before
    fun setUp() {
        // Stub only the support email intent. A catch-all such as not(isInternal()) also stubs
        // androidx.test's EmptyActivity, which ActivityScenario.close() launches, and each test then
        // waits out ActivityScenario's 45 s timeout.
        intending(hasAction(Intent.ACTION_SENDTO)).respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, null))
    }

    @After
    fun tearDown() {
        scenario?.close()
    }

    private fun openAbout() {
        scenario = launchMainActivity()
        compose.waitForText(str(R.string.add_widget))
        compose.onNodeWithContentDescription(str(R.string.about_button_description)).performClick()
        compose.waitForText(str(R.string.short_about))
    }

    @Test
    fun aboutOpensFromHomeAndShowsInfo() {
        openAbout()
        compose.onNodeWithText(str(R.string.about)).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.short_about)).assertIsDisplayed()
    }

    @Test
    fun contactButtonSendsEmailIntentWithSupportAddress() {
        openAbout()
        compose.waitForText(str(R.string.contact_via_email))
        compose.onNodeWithText(str(R.string.contact_via_email)).performClick()
        intended(
            allOf(
                hasAction(Intent.ACTION_SENDTO),
                hasData("mailto:"),
                hasExtra(Intent.EXTRA_EMAIL, arrayOf(Fixtures.SUPPORT_EMAIL)),
            ),
        )
    }

    @Test
    fun aboutShowsDecorativeGrid() {
        openAbout()
        compose.waitUntil(timeoutMillis = 10_000) {
            compose
                .onAllNodesWithContentDescription(str(R.string.blocks_description))
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    @Test
    fun contactLinkLinesUpWithParagraphs() {
        openAbout()
        compose.waitForText(str(R.string.contact_via_email))
        val paragraph = compose.onNodeWithText(str(R.string.short_about)).getBoundsInRoot()
        val contact = compose.onNodeWithText(str(R.string.contact_via_email), useUnmergedTree = true).getBoundsInRoot()
        val delta = (contact.left - paragraph.left).value
        assertTrue("contact text starts ${delta}dp from the paragraph edge", delta in -1f..1f)
    }

    @Test
    fun backFromAboutReturnsHome() {
        openAbout()
        compose.onNodeWithContentDescription(str(R.string.back_button_description)).performClick()
        compose.waitForText(str(R.string.add_widget))
        compose.onNodeWithText(str(R.string.app_name)).assertIsDisplayed()
    }

    @Test
    fun titleIsHeading() {
        openAbout()
        compose
            .onNodeWithText(str(R.string.about))
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    }

    @Test
    fun backButtonIsLabelledAndClickable() {
        openAbout()
        compose
            .onNodeWithContentDescription(str(R.string.back_button_description))
            .assertHasClickAction()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
    }

    @Test
    fun contactActionIsButton() {
        openAbout()
        compose.waitForText(str(R.string.contact_via_email))
        compose
            .onNodeWithText(str(R.string.contact_via_email))
            .assertHasClickAction()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
    }
}
