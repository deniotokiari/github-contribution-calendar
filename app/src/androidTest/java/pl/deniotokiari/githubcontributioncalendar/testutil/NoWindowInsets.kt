package pl.deniotokiari.githubcontributioncalendar.testutil

import android.app.Activity
import android.view.View
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Makes the activity's content see no window insets (status bar, navigation bar, cutout), so a golden
 * doesn't depend on the device's system bars. The arm64 ATD emulator used to record goldens on a Mac shows
 * no status bar (top inset 0), while the x86_64 one on CI does (~127 px), and the app pads its content by
 * that inset. Call it on the main thread (`scenario.onActivity`), then wait for idle before capturing.
 */
fun Activity.dispatchNoWindowInsets() {
    val content = findViewById<View>(android.R.id.content)
    ViewCompat.setOnApplyWindowInsetsListener(content) { _, _ ->
        // Setting a type marks the insets as not consumed, so they still reach the children; every type is 0.
        WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.systemBars(), Insets.NONE).build()
    }
    ViewCompat.requestApplyInsets(content)
}
