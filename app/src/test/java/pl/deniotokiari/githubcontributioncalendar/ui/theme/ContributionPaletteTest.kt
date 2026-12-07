package pl.deniotokiari.githubcontributioncalendar.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Test

class ContributionPaletteTest {
    private val light = listOf(0xFFEBEDF0, 0xFF9BE9A8, 0xFF40C463, 0xFF30A14E, 0xFF216E39).map { it.toInt() }
    private val dark = listOf(0xFF161B22, 0xFF0E4429, 0xFF006D32, 0xFF26A641, 0xFF39D353).map { it.toInt() }

    @Test
    fun `light theme keeps the API colors`() {
        assertEquals(light, ContributionPalette.forTheme(light, dark = false))
    }

    @Test
    fun `dark theme maps each light level to its dark level`() {
        assertEquals(dark, ContributionPalette.forTheme(light, dark = true))
    }

    @Test
    fun `dark theme keeps colors outside the light palette`() {
        val seasonal = 0xFFFFEE4A.toInt()

        assertEquals(listOf(seasonal, dark[2]), ContributionPalette.forTheme(listOf(seasonal, light[2]), dark = true))
    }
}
