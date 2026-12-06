package pl.deniotokiari.githubcontributioncalendar.ui.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppWidgetReceiverTest {
    @Test
    fun `prefers the extra id over existing ids`() {
        assertEquals(5, AppWidgetReceiver.selectWidgetId(extraId = 5, allIds = intArrayOf(9, 7, 5)))
    }

    @Test
    fun `falls back to the last id when the extra is missing`() {
        assertEquals(7, AppWidgetReceiver.selectWidgetId(extraId = 0, allIds = intArrayOf(9, 7)))
    }

    @Test
    fun `returns null with no extra and no widgets`() {
        assertNull(AppWidgetReceiver.selectWidgetId(extraId = 0, allIds = intArrayOf()))
    }
}
