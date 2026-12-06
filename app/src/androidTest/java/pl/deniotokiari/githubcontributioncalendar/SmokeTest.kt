package pl.deniotokiari.githubcontributioncalendar

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.deniotokiari.githubcontributioncalendar.ui.activity.MainActivity

@RunWith(AndroidJUnit4::class)
class SmokeTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun appLaunchesToHomeWithTitle() {
        compose.onNodeWithText(context.getString(R.string.app_name)).assertIsDisplayed()
    }

    // Second case: proves clearPackageData isolation (fresh install state each test)
    @Test
    fun freshInstallShowsAddWidget() {
        compose.onNodeWithText(context.getString(R.string.add_widget)).assertIsDisplayed()
    }
}
