@file:Suppress("ktlint:standard:filename") // Named for renderWidget, the entry point.

package pl.deniotokiari.githubcontributioncalendar.testutil

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.RemoteViews
import android.widget.TextView
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.appwidget.AppWidgetId
import androidx.glance.appwidget.runComposition
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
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
 *
 * [night] is the theme the app renders in; [hostNight] the theme of the host applying the views.
 * They differ when the system theme changes after the last render.
 *
 * The widget reads its data from DataStore Flows inside the composition, so the first composition
 * can still be the loading layout. This waits until no new rendering arrives for [SETTLE_MS] and
 * uses the last one, instead of racing the first DataStore read.
 */
@OptIn(ExperimentalGlanceApi::class)
suspend fun renderWidget(
    widgetId: Int,
    size: DpSize = DpSize(300.dp, 150.dp),
    night: Boolean = false,
    hostNight: Boolean = night,
): RenderedWidget {
    val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
    val remoteViews =
        coroutineScope {
            val renders = Channel<RemoteViews>(Channel.UNLIMITED)
            val session =
                launch {
                    AppWidget()
                        .runComposition(targetContext.withNightMode(night), AppWidgetId(widgetId), sizes = listOf(size))
                        .collect { renders.send(it) }
                }

            try {
                var latest = withTimeout(FIRST_RENDER_TIMEOUT_MS) { renders.receive() }
                while (true) {
                    latest = withTimeoutOrNull(SETTLE_MS) { renders.receive() } ?: break
                }
                latest
            } finally {
                session.cancel()
            }
        }

    return inflate(targetContext.withNightMode(hostNight), remoteViews)
}

private const val FIRST_RENDER_TIMEOUT_MS = 10_000L
private const val SETTLE_MS = 1_000L

/** [renderWidget], drawn into a bitmap at [size] (in px on this device) for golden screenshots. */
suspend fun renderWidgetBitmap(
    widgetId: Int,
    size: DpSize = DpSize(300.dp, 150.dp),
    night: Boolean = false,
): Bitmap {
    val density =
        InstrumentationRegistry
            .getInstrumentation()
            .targetContext.resources.displayMetrics.density
    val rendered = renderWidget(widgetId, size, night)
    return rendered.root.captureBitmap((size.width.value * density).toInt(), (size.height.value * density).toInt())
}

/**
 * Like [renderWidget], but keeps the Glance session open: emits the first composition, then one
 * rendering per recomposition (what the host sees after `update` while a session is alive).
 */
@OptIn(ExperimentalGlanceApi::class)
fun renderWidgetSession(
    widgetId: Int,
    size: DpSize = DpSize(300.dp, 150.dp),
): Flow<RenderedWidget> {
    val context = InstrumentationRegistry.getInstrumentation().targetContext

    return AppWidget()
        .runComposition(context, AppWidgetId(widgetId), sizes = listOf(size))
        .map { inflate(context, it) }
}

private fun inflate(
    context: Context,
    remoteViews: RemoteViews,
): RenderedWidget {
    lateinit var root: View

    InstrumentationRegistry.getInstrumentation().runOnMainSync {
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
