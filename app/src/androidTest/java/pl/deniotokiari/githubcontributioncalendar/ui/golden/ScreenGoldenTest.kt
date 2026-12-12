package pl.deniotokiari.githubcontributioncalendar.ui.golden

import android.app.Activity
import android.app.Instrumentation
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Rect
import android.provider.Settings
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.espresso.intent.rule.IntentsRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.deniotokiari.githubcontributioncalendar.BuildConfig
import pl.deniotokiari.githubcontributioncalendar.R
import pl.deniotokiari.githubcontributioncalendar.data.model.Contributions
import pl.deniotokiari.githubcontributioncalendar.testutil.Fixtures
import pl.deniotokiari.githubcontributioncalendar.testutil.NightMode
import pl.deniotokiari.githubcontributioncalendar.testutil.ScenarioSeeder
import pl.deniotokiari.githubcontributioncalendar.testutil.TestWidgets
import pl.deniotokiari.githubcontributioncalendar.testutil.assertGolden
import pl.deniotokiari.githubcontributioncalendar.testutil.dispatchNoWindowInsets
import pl.deniotokiari.githubcontributioncalendar.testutil.launchMainActivity
import pl.deniotokiari.githubcontributioncalendar.testutil.mask
import pl.deniotokiari.githubcontributioncalendar.testutil.str
import pl.deniotokiari.githubcontributioncalendar.testutil.waitForText
import pl.deniotokiari.githubcontributioncalendar.ui.activity.AppWidgetConfigurationActivity

/** Golden screenshots of the app screens, light and dark. Re-record with scripts/record-goldens.sh. */
@RunWith(AndroidJUnit4::class)
class ScreenGoldenTest {
    @get:Rule
    val intents = IntentsRule()

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private var scenario: ActivityScenario<out Activity>? = null

    @Before
    fun setUp() {
        // Stub only the battery optimization prompt (config screen), answered right away. A catch-all
        // such as not(isInternal()) also stubs androidx.test's EmptyActivity, which
        // ActivityScenario.close() launches, and each test then waits out its 45 s timeout.
        intending(
            hasAction(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS),
        ).respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, null))
    }

    @After
    fun tearDown() {
        scenario?.close()
        NightMode.reset()
    }

    @Test
    fun homeContentLight() = homeContent(night = false)

    @Test
    fun homeContentDark() = homeContent(night = true)

    @Test
    fun homeEmptyLight() = homeEmpty(night = false)

    @Test
    fun homeEmptyDark() = homeEmpty(night = true)

    @Test
    fun userDataLight() = userData(night = false)

    @Test
    fun userDataDark() = userData(night = true)

    @Test
    fun aboutLight() = about(night = false)

    @Test
    fun aboutDark() = about(night = true)

    @Test
    fun configLight() = config(night = false)

    @Test
    fun configDark() = config(night = true)

    private fun homeContent(night: Boolean) {
        seedUserWithData()
        launchMain(night)
        compose.waitForText(Fixtures.USER_WITH_DATA)
        capture("home_content", night)
    }

    private fun homeEmpty(night: Boolean) {
        launchMain(night)
        compose.waitForText(str(R.string.add_widget))
        capture("home_empty", night)
    }

    private fun userData(night: Boolean) {
        seedUserWithData()
        launchMain(night)
        compose.waitForText(Fixtures.USER_WITH_DATA)
        compose.onAllNodesWithText(Fixtures.USER_WITH_DATA)[0].performClick()
        compose.waitForText(str(R.string.block_size))
        capture("user_data", night)
    }

    private fun about(night: Boolean) {
        launchMain(night)
        compose.waitForText(str(R.string.add_widget))
        compose.onNodeWithContentDescription(str(R.string.about_button_description)).performClick()
        compose.waitForText(str(R.string.short_about))
        // The version changes with every release; masking it keeps the golden valid across version bumps.
        val version = str(R.string.version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)
        capture("about", night, masked = listOf(rowOfText(version)))
    }

    private fun config(night: Boolean) {
        NightMode.set(night)
        val intent =
            Intent(context, AppWidgetConfigurationActivity::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, TestWidgets.EMPTY)
        scenario = ActivityScenario.launch<AppWidgetConfigurationActivity>(intent)
        compose.waitForText(str(R.string.username))
        capture("config", night)
    }

    private fun launchMain(night: Boolean) {
        NightMode.set(night)
        scenario = launchMainActivity()
    }

    private fun seedUserWithData() =
        runBlocking {
            ScenarioSeeder(
                context,
            ).widget(Fixtures.USER_WITH_DATA, TestWidgets.WITH_DATA, Contributions(Fixtures.COLORS))
        }

    private fun capture(
        area: String,
        night: Boolean,
        masked: List<Rect> = emptyList(),
    ) {
        scenario?.onActivity { it.dispatchNoWindowInsets() }
        compose.waitForIdle()
        assertActivityNight(night)
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        assertGolden("${area}_${if (night) "dark" else "light"}", if (masked.isEmpty()) image else image.mask(masked))
    }

    /**
     * The full-width row (px, in the root the capture comes from) of the node showing [text], so the mask
     * doesn't depend on the text's width or alignment.
     */
    private fun rowOfText(text: String): Rect {
        val bounds = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        return Rect(root.left.toInt(), bounds.top.toInt(), root.right.toInt(), bounds.bottom.toInt() + 1)
    }

    /** The theme must be the one asked for: per-app night mode is kept by the system between tests. */
    private fun assertActivityNight(night: Boolean) {
        var uiMode = 0
        scenario?.onActivity { uiMode = it.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK }
        val expected = if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        assertEquals("activity night mode", expected, uiMode)
    }
}
