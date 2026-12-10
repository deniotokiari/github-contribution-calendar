package pl.deniotokiari.githubcontributioncalendar.testutil

import android.graphics.Bitmap
import android.graphics.Rect
import androidx.core.os.bundleOf
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GoldenCompareTest {
    private fun bitmap(
        width: Int = 10,
        height: Int = 10,
        color: Int = WHITE,
    ): Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    private fun withPixels(
        base: Bitmap,
        count: Int,
        color: Int,
    ): Bitmap = base.copy(Bitmap.Config.ARGB_8888, true).apply { repeat(count) { setPixel(it * 7, it * 3, color) } }

    @Test
    fun identicalBitmapsHaveNoDiff() {
        val diff = compareBitmaps(bitmap(), bitmap())

        assertEquals(0, diff.differing)
        assertTrue(diff.withinTolerance())
    }

    @Test
    fun deltaOfTwoIsIgnored() {
        val diff = compareBitmaps(bitmap(), withPixels(bitmap(), 1, 0xFFFDFDFD.toInt()))

        assertEquals(0, diff.differing)
    }

    @Test
    fun deltaOfThreeCounts() {
        val actual = bitmap().copy(Bitmap.Config.ARGB_8888, true).apply { setPixel(4, 6, 0xFFFCFCFC.toInt()) }

        val diff = compareBitmaps(bitmap(), actual)

        assertEquals(1, diff.differing)
        assertEquals(3, diff.maxDelta)
        assertEquals(Rect(4, 6, 5, 7), diff.box)
    }

    @Test
    fun smallScatteredDiffIsWithinTolerance() {
        val diff = compareBitmaps(bitmap(100, 100), withPixels(bitmap(100, 100), 5, 0xFFF5F5F5.toInt()))

        assertEquals(5, diff.differing)
        assertEquals(0.0005, diff.differingRatio, 1e-9)
        assertTrue(diff.withinTolerance())
    }

    @Test
    fun diffOverRatioFails() {
        val diff = compareBitmaps(bitmap(100, 100), withPixels(bitmap(100, 100), 6, 0xFFF5F5F5.toInt()))

        assertFalse(diff.withinTolerance())
    }

    @Test
    fun singleLargeDeltaFails() {
        val diff = compareBitmaps(bitmap(100, 100), withPixels(bitmap(100, 100), 1, 0xFFDEDEDE.toInt()))

        assertEquals(33, diff.maxDelta)
        assertFalse(diff.withinTolerance())
    }

    @Test
    fun sizeMismatchIsNotWithinTolerance() {
        val diff = compareBitmaps(bitmap(10, 10), bitmap(10, 11))

        assertFalse(diff.sizeMatches)
        assertFalse(diff.withinTolerance())
        assertTrue(diff.toString(), diff.toString().contains("10x10 vs 10x11"))
    }

    @Test
    fun missingGoldenFailsInVerifyMode() {
        val error =
            assertThrows(AssertionError::class.java) {
                assertGolden("does_not_exist", bitmap(), GoldenMode.VERIFY)
            }

        val message = error.message.orEmpty()
        assertTrue(message, message.contains("No golden for does_not_exist"))
        assertTrue(message, message.contains("scripts/record-goldens.sh"))
    }

    @Test
    fun recordModeOnlyForExactArgument() {
        assertEquals(GoldenMode.RECORD, goldenMode(bundleOf("goldens" to "record")))
        assertEquals(GoldenMode.VERIFY, goldenMode(bundleOf("goldens" to "Record")))
        assertEquals(GoldenMode.VERIFY, goldenMode(bundleOf("goldens" to "true")))
        assertEquals(GoldenMode.VERIFY, goldenMode(bundleOf()))
    }

    @Test
    fun maskFillsOnlyTheRegions() {
        val masked = bitmap(10, 10).mask(listOf(Rect(2, 3, 4, 5)))

        assertEquals(GoldenMask.COLOR, masked.getPixel(2, 3))
        assertEquals(GoldenMask.COLOR, masked.getPixel(3, 4))
        assertEquals(WHITE, masked.getPixel(4, 5))
        assertEquals(WHITE, masked.getPixel(1, 3))
    }

    @Test
    fun maskHidesDifferencesInsideTheRegion() {
        val changed = bitmap(10, 10).copy(Bitmap.Config.ARGB_8888, true).apply { setPixel(3, 4, 0xFF000000.toInt()) }
        val region = listOf(Rect(2, 3, 4, 5))

        assertEquals(0, compareBitmaps(bitmap(10, 10).mask(region), changed.mask(region)).differing)
    }

    @Test
    fun recordModeNeverFails() {
        assertGolden("does_not_exist", bitmap(), GoldenMode.RECORD)
    }

    private companion object {
        const val WHITE = 0xFFFFFFFF.toInt()
    }
}
