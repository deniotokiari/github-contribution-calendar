package pl.deniotokiari.githubcontributioncalendar.core

import android.content.res.Resources
import android.util.DisplayMetrics
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class IntExtensionTest {
    private val displayMetrics = DisplayMetrics()

    @Before
    fun setUp() {
        mockkStatic(Resources::class)
        every { Resources.getSystem() } returns
            mockk { every { displayMetrics } returns this@IntExtensionTest.displayMetrics }
    }

    @After
    fun tearDown() {
        unmockkStatic(Resources::class)
    }

    @Test
    fun `given a 2x density, when px, then dp are doubled`() {
        // Given
        displayMetrics.density = 2f

        // When
        val px = 40.px

        // Then
        assertEquals(80, px)
    }

    @Test
    fun `given a fractional density, when px, then the result is truncated`() {
        // Given
        displayMetrics.density = 2.625f

        // When
        val px = 3.px

        // Then
        assertEquals(7, px)
    }
}
