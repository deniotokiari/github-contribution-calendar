package pl.deniotokiari.githubcontributioncalendar.testutil

import android.app.UiModeManager
import androidx.test.platform.app.InstrumentationRegistry

/**
 * Forces light or dark for the app under test only (per-app night mode, API 31+), not the device. Set it
 * before launching an activity; [reset] in `@After`, because the system keeps the setting between tests.
 */
object NightMode {
    fun set(night: Boolean) {
        uiModeManager().setApplicationNightMode(
            if (night) UiModeManager.MODE_NIGHT_YES else UiModeManager.MODE_NIGHT_NO,
        )
    }

    fun reset() {
        uiModeManager().setApplicationNightMode(UiModeManager.MODE_NIGHT_AUTO)
    }

    private fun uiModeManager(): UiModeManager =
        InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(UiModeManager::class.java)
}
