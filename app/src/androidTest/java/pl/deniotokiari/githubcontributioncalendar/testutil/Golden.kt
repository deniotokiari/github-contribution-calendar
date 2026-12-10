@file:Suppress("ktlint:standard:filename") // Named for golden screenshots, the topic of every declaration.

package pl.deniotokiari.githubcontributioncalendar.testutil

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.Bundle
import android.view.View
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.services.storage.TestStorage
import org.junit.Assert.fail
import kotlin.math.abs
import kotlin.math.max

/**
 * Golden screenshots: renders are compared with `app/src/androidTest/assets/goldens/<name>.png`.
 * Goldens are recorded on the `pixel6Api34` managed device with swiftshader (`scripts/record-goldens.sh`);
 * the same device renders identically on a Mac and on CI.
 */
object GoldenTolerance {
    /** A pixel counts as different when any channel differs by more than this. */
    const val CHANNEL_DELTA = 2

    /** Fail when more than this share of the pixels differ (0.05%). */
    const val MAX_DIFFERING_RATIO = 0.0005

    /** Fail when any single pixel differs by more than this in a channel. */
    const val MAX_PIXEL_DELTA = 32
}

enum class GoldenMode { VERIFY, RECORD }

/** Regions that change on their own (such as the app version) are painted over before comparing. */
object GoldenMask {
    const val COLOR = 0xFFFF00FF.toInt() // Magenta: easy to spot in a golden, never a theme color.
}

/** A copy with every region in [regions] (px, right/bottom exclusive) filled with [GoldenMask.COLOR]. */
fun Bitmap.mask(regions: List<Rect>): Bitmap =
    copy(Bitmap.Config.ARGB_8888, true).also { copy ->
        val canvas = Canvas(copy)
        val paint = Paint().apply { color = GoldenMask.COLOR }
        regions.forEach { canvas.drawRect(it, paint) }
    }

data class GoldenDiff(
    val expectedSize: Pair<Int, Int>,
    val actualSize: Pair<Int, Int>,
    val differing: Int,
    val maxDelta: Int,
    val box: Rect?,
) {
    val sizeMatches: Boolean get() = expectedSize == actualSize

    val differingRatio: Double get() = differing.toDouble() / (expectedSize.first * expectedSize.second)

    fun withinTolerance(): Boolean =
        sizeMatches &&
            differingRatio <= GoldenTolerance.MAX_DIFFERING_RATIO &&
            maxDelta <= GoldenTolerance.MAX_PIXEL_DELTA

    override fun toString(): String {
        if (!sizeMatches) {
            return "size ${expectedSize.first}x${expectedSize.second} vs ${actualSize.first}x${actualSize.second}"
        }
        val percent = "%.3f".format(differingRatio * 100)
        return "${expectedSize.first}x${expectedSize.second}: $differing pixels differ ($percent%), " +
            "max channel delta $maxDelta, box ${box?.toShortString() ?: "none"}"
    }
}

/** Compares [actual] with [expected] pixel by pixel. A size mismatch gives `sizeMatches = false`. */
fun compareBitmaps(
    expected: Bitmap,
    actual: Bitmap,
): GoldenDiff {
    val expectedSize = expected.width to expected.height
    val actualSize = actual.width to actual.height
    if (expectedSize != actualSize) return GoldenDiff(expectedSize, actualSize, 0, 0, null)

    val width = expected.width
    val a = expected.pixels()
    val b = actual.pixels()
    var differing = 0
    var maxDelta = 0
    var box: Rect? = null
    for (index in a.indices) {
        val delta = channelDelta(a[index], b[index])
        if (delta <= GoldenTolerance.CHANNEL_DELTA) continue
        differing++
        maxDelta = max(maxDelta, delta)
        val x = index % width
        val y = index / width
        box = box?.apply { union(x, y, x + 1, y + 1) } ?: Rect(x, y, x + 1, y + 1)
    }
    return GoldenDiff(expectedSize, actualSize, differing, maxDelta, box)
}

/** [actual] dimmed to 30% over white, with differing pixels in pure red. Sizes must match. */
fun diffBitmap(
    expected: Bitmap,
    actual: Bitmap,
): Bitmap {
    val result = Bitmap.createBitmap(actual.width, actual.height, Bitmap.Config.ARGB_8888)
    Canvas(result).apply {
        drawColor(Color.WHITE)
        drawBitmap(actual, 0f, 0f, Paint().apply { alpha = DIMMED_ALPHA })
    }
    val a = expected.pixels()
    val b = actual.pixels()
    for (index in a.indices) {
        if (channelDelta(a[index], b[index]) > GoldenTolerance.CHANNEL_DELTA) {
            result.setPixel(index % actual.width, index / actual.width, Color.RED)
        }
    }
    return result
}

/** RECORD only for the exact runner argument `goldens=record`; anything else verifies. */
fun goldenMode(arguments: Bundle = InstrumentationRegistry.getArguments()): GoldenMode =
    if (arguments.getString(MODE_ARGUMENT) == RECORD_VALUE) GoldenMode.RECORD else GoldenMode.VERIFY

/**
 * VERIFY: fails when [actual] isn't within [GoldenTolerance] of the golden [name], or there is no golden,
 * writing `<name>_actual/_expected/_diff.png` to Test Storage. RECORD: writes `<name>_actual.png` only.
 */
fun assertGolden(
    name: String,
    actual: Bitmap,
    mode: GoldenMode = goldenMode(),
) {
    if (mode == GoldenMode.RECORD) {
        writeOutput("${name}_actual", actual)
        return
    }
    val expected = loadGolden(name)
    if (expected == null) {
        writeOutput("${name}_actual", actual)
        fail("No golden for $name. Record: scripts/record-goldens.sh")
        return
    }
    val diff = compareBitmaps(expected, actual)
    if (diff.withinTolerance()) return

    writeOutput("${name}_actual", actual)
    writeOutput("${name}_expected", expected)
    if (diff.sizeMatches) writeOutput("${name}_diff", diffBitmap(expected, actual))
    fail("$name: $diff (actual/expected/diff PNGs in Test Storage under $OUTPUT_DIR/)")
}

/** Measures, lays out and draws this view at exactly [widthPx] x [heightPx] on the main thread. */
fun View.captureBitmap(
    widthPx: Int,
    heightPx: Int,
): Bitmap {
    lateinit var bitmap: Bitmap
    InstrumentationRegistry.getInstrumentation().runOnMainSync {
        measure(
            View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY),
        )
        layout(0, 0, widthPx, heightPx)
        bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        draw(Canvas(bitmap))
    }
    return bitmap
}

private fun loadGolden(name: String): Bitmap? {
    val assets = InstrumentationRegistry.getInstrumentation().context.assets
    val file = "$name.png"
    if (assets.list(GOLDENS_ASSET_DIR)?.contains(file) != true) return null
    return assets.open("$GOLDENS_ASSET_DIR/$file").use(BitmapFactory::decodeStream)
}

private fun writeOutput(
    file: String,
    bitmap: Bitmap,
) {
    TestStorage().openOutputFile("$OUTPUT_DIR/$file.png").use { stream ->
        bitmap.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, stream)
    }
}

private fun Bitmap.pixels(): IntArray = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

/** The largest absolute difference over the A, R, G and B channels. */
private fun channelDelta(
    a: Int,
    b: Int,
): Int {
    if (a == b) return 0
    return CHANNEL_SHIFTS.maxOf { shift -> abs((a shr shift and BYTE_MASK) - (b shr shift and BYTE_MASK)) }
}

private const val MODE_ARGUMENT = "goldens"
private const val RECORD_VALUE = "record"
private const val GOLDENS_ASSET_DIR = "goldens"
private const val OUTPUT_DIR = "goldens"
private const val PNG_QUALITY = 100
private const val DIMMED_ALPHA = 77 // 30% of 255
private const val BYTE_MASK = 0xFF
private val CHANNEL_SHIFTS = intArrayOf(0, 8, 16, 24)
