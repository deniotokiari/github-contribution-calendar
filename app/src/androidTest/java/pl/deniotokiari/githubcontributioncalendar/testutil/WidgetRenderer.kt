@file:Suppress("ktlint:standard:filename") // Named for renderWidget, the entry point.

package pl.deniotokiari.githubcontributioncalendar.testutil

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.AppWidgetId
import androidx.glance.appwidget.compose
import androidx.test.platform.app.InstrumentationRegistry
import pl.deniotokiari.githubcontributioncalendar.ui.widget.AppWidget

/** A widget rendered through Glance and inflated into real views. */
class RenderedWidget(
    val layoutId: Int,
    val root: View,
) {
    fun hasText(text: String): Boolean = views().any { it is TextView && it.text?.toString() == text }

    fun hasContentDescription(text: String): Boolean = views().any { it.contentDescription?.toString() == text }

    fun hasProgressBar(): Boolean = views().any { it is ProgressBar }

    /** RGB values (alpha dropped) of the first image's pixels, or empty if there is no bitmap image. */
    fun imageRgbColors(): Set<Int> {
        val bitmap =
            views()
                .filterIsInstance<ImageView>()
                .firstNotNullOfOrNull { (it.drawable as? BitmapDrawable)?.bitmap }
                ?: return emptySet()
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return pixels.filter { Color.alpha(it) != 0 }.map { it and 0xFFFFFF }.toSet()
    }

    private fun views(): Sequence<View> =
        sequence {
            val stack = ArrayDeque(listOf(root))
            while (stack.isNotEmpty()) {
                val view = stack.removeLast()
                yield(view)
                if (view is ViewGroup) {
                    for (index in 0 until view.childCount) stack.addLast(view.getChildAt(index))
                }
            }
        }
}

/**
 * Runs [AppWidget]'s composition for [widgetId] (as the host would on an update) and applies the
 * resulting RemoteViews into a FrameLayout. Composition errors are rethrown and fail the test; the
 * layout-id check in callers is a defensive guard in case Glance ever swallows them.
 */
suspend fun renderWidget(
    widgetId: Int,
    size: DpSize = DpSize(300.dp, 150.dp),
    night: Boolean = false,
): RenderedWidget {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val context = instrumentation.targetContext.withNightMode(night)
    val remoteViews = AppWidget().compose(context, AppWidgetId(widgetId), size = size)
    lateinit var root: View

    instrumentation.runOnMainSync {
        val parent = FrameLayout(context)
        root = remoteViews.apply(context, parent)
        parent.addView(root)
    }

    return RenderedWidget(layoutId = remoteViews.layoutId, root = root)
}

private fun Context.withNightMode(night: Boolean): Context {
    val configuration = Configuration(resources.configuration)
    val mode = if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
    configuration.uiMode = (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or mode
    return createConfigurationContext(configuration)
}
