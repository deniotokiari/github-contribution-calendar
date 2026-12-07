package pl.deniotokiari.githubcontributioncalendar.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeTokensTest {
    @Test
    fun `light scheme uses spec tokens`() {
        assertEquals(Color(0xFFFFFFFF), LightColorScheme.background)
        assertEquals(Color(0xFF1F2328), LightColorScheme.onBackground)
        assertEquals(Color(0xFF59636E), LightColorScheme.onSurfaceVariant)
        assertEquals(Color(0xFF0969DA), LightColorScheme.primary)
        assertEquals(Color(0xFFD1D9E0), LightColorScheme.outline)
        assertEquals(Color(0xFFD1242F), LightColorScheme.error)
    }

    @Test
    fun `dark scheme uses spec tokens and dialog surface`() {
        assertEquals(Color(0xFF0D1117), DarkColorScheme.background)
        assertEquals(Color(0xFFF0F6FC), DarkColorScheme.onBackground)
        assertEquals(Color(0xFF4493F8), DarkColorScheme.primary)
        assertEquals(Color(0xFF3D444D), DarkColorScheme.outline)
        assertEquals(Color(0xFF151B23), DarkColorScheme.surfaceContainerHigh)
    }

    @Test
    fun `primary button and contribution levels`() {
        assertEquals(Color(0xFF1F883D), LightAppColors.primaryButton)
        assertEquals(Color(0xFF238636), DarkAppColors.primaryButton)
        assertEquals(5, LightAppColors.contributionLevels.size)
        assertEquals(5, DarkAppColors.contributionLevels.size)
        assertEquals(Color(0xFF39D353), DarkAppColors.contributionLevels[4])
    }

    @Test
    fun `typography follows spec sizes`() {
        assertEquals(20f, Typography.titleLarge.fontSize.value)
        assertEquals(14f, Typography.titleSmall.fontSize.value)
        assertEquals(16f, Typography.labelLarge.fontSize.value)
        assertEquals(12f, Typography.bodySmall.fontSize.value)
    }
}
