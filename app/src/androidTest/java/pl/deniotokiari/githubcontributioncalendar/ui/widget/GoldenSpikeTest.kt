package pl.deniotokiari.githubcontributioncalendar.ui.widget

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.util.Base64
import android.util.Log
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import pl.deniotokiari.githubcontributioncalendar.data.model.Contributions
import pl.deniotokiari.githubcontributioncalendar.testutil.Fixtures
import pl.deniotokiari.githubcontributioncalendar.testutil.ScenarioSeeder
import pl.deniotokiari.githubcontributioncalendar.testutil.TestWidgets
import pl.deniotokiari.githubcontributioncalendar.testutil.renderWidget
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.max

/**
 * THROWAWAY SPIKE: measures how far the CI emulator (x86_64) renders from a golden recorded on an
 * arm64 Mac with the same managed device and swiftshader. Not for merge.
 */
@RunWith(AndroidJUnit4::class)
class GoldenSpikeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val seeder = ScenarioSeeder(context)

    @Test
    fun widgetDataLight() =
        runBlocking {
            seeder.widget(Fixtures.USER_WITH_DATA, TestWidgets.WITH_DATA, Contributions(Fixtures.COLORS))
            check("widget_data_light", capture(renderWidget(TestWidgets.WITH_DATA).root))
        }

    @Test
    fun widgetDataDark() =
        runBlocking {
            seeder.widget(Fixtures.USER_WITH_DATA, TestWidgets.WITH_DATA, Contributions(Fixtures.COLORS))
            check("widget_data_dark", capture(renderWidget(TestWidgets.WITH_DATA, night = true).root))
        }

    @Test
    fun widgetFailingLight() =
        runBlocking {
            seeder.widget(Fixtures.USER_FAILING, TestWidgets.FAILING, null)
            check("widget_failing_light", capture(renderWidget(TestWidgets.FAILING).root))
        }

    private fun capture(root: View): Bitmap {
        val density = context.resources.displayMetrics.density
        val width = (300 * density).toInt()
        val height = (150 * density).toInt()
        lateinit var bitmap: Bitmap
        instrumentation.runOnMainSync {
            root.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
            )
            root.layout(0, 0, width, height)
            bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bitmap))
        }
        return bitmap
    }

    private fun check(
        name: String,
        actual: Bitmap,
    ) {
        save(name, actual)
        val golden =
            runCatching { instrumentation.context.assets.open("goldens/$name.png").use(BitmapFactory::decodeStream) }
                .getOrNull()
        if (golden == null) {
            Log.i(TAG, "$name: no golden, recorded actual only")
            return
        }
        val stats = diff(golden, actual)
        Log.i(TAG, "$name: $stats")
        if (stats.differing > 0) fail("$name: $stats")
    }

    private fun save(
        name: String,
        bitmap: Bitmap,
    ) {
        val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let { dir ->
            runCatching { File(dir, "$name.png").writeBytes(bytes) }
                .onSuccess { Log.i(TAG, "$name: wrote $dir/$name.png") }
                .onFailure { Log.w(TAG, "$name: could not write to $dir", it) }
        } ?: Log.w(TAG, "$name: no additionalTestOutputDir argument")
        val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
        encoded.chunked(3000).forEachIndexed { index, chunk -> Log.i(TAG, "PNG $name $index $chunk") }
        Log.i(TAG, "PNG $name END")
    }

    private data class Stats(
        val width: Int,
        val height: Int,
        val differing: Int,
        val maxDelta: Int,
        val over8: Int,
        val over32: Int,
        val box: String,
    ) {
        override fun toString() =
            "${width}x$height differing=$differing (${"%.3f".format(differing * 100.0 / (width * height))}%) " +
                "maxDelta=$maxDelta over8=$over8 over32=$over32 box=$box"
    }

    private fun diff(
        golden: Bitmap,
        actual: Bitmap,
    ): Stats {
        if (golden.width != actual.width || golden.height != actual.height) {
            fail("size ${golden.width}x${golden.height} vs ${actual.width}x${actual.height}")
        }
        val w = golden.width
        val h = golden.height
        val a = IntArray(w * h).also { golden.getPixels(it, 0, w, 0, 0, w, h) }
        val b = IntArray(w * h).also { actual.getPixels(it, 0, w, 0, 0, w, h) }
        var differing = 0
        var maxDelta = 0
        var over8 = 0
        var over32 = 0
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (i in a.indices) {
            if (a[i] == b[i]) continue
            val delta = (0..24 step 8).maxOf { shift -> abs((a[i] shr shift and 0xFF) - (b[i] shr shift and 0xFF)) }
            differing++
            maxDelta = max(maxDelta, delta)
            if (delta > 8) over8++
            if (delta > 32) over32++
            val x = i % w
            val y = i / w
            minX = minOf(minX, x)
            minY = minOf(minY, y)
            maxX = max(maxX, x)
            maxY = max(maxY, y)
        }
        val box = if (differing == 0) "none" else "($minX,$minY)-($maxX,$maxY)"
        return Stats(w, h, differing, maxDelta, over8, over32, box)
    }

    private companion object {
        const val TAG = "GoldenSpike"
    }
}
