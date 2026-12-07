package pl.deniotokiari.githubcontributioncalendar.ui.theme

import androidx.compose.ui.graphics.Color

// Tokens from design/v17/DESIGN.md, section 2.

internal object LightTokens {
    val background = Color(0xFFFFFFFF)
    val surfaceSubtle = Color(0xFFF6F8FA)
    val textPrimary = Color(0xFF1F2328)
    val textSecondary = Color(0xFF59636E)
    val border = Color(0xFFD1D9E0)
    val accent = Color(0xFF0969DA)
    val primaryButton = Color(0xFF1F883D)
    val danger = Color(0xFFD1242F)
}

internal object DarkTokens {
    val background = Color(0xFF0D1117)
    val surfaceSubtle = Color(0xFF151B23)
    val textPrimary = Color(0xFFF0F6FC)
    val textSecondary = Color(0xFF9198A1)
    val border = Color(0xFF3D444D)
    val accent = Color(0xFF4493F8)
    val primaryButton = Color(0xFF238636)
    val danger = Color(0xFFF85149)
}

val OnPrimaryButton = Color(0xFFFFFFFF)

/** Contribution levels L0 (none) to L4 (most). */
val LightContributionLevels =
    listOf(
        Color(0xFFEBEDF0),
        Color(0xFF9BE9A8),
        Color(0xFF40C463),
        Color(0xFF30A14E),
        Color(0xFF216E39),
    )

// Legacy palette, still used by AboutScreen's decorative grid. Remove when the About
// screen moves to the v17 design.
val Purple80 = Color(0xFFD0BCFF)
val PurpleGrey80 = Color(0xFFCCC2DC)
val Pink80 = Color(0xFFEFB8C8)
val Purple40 = Color(0xFF6650a4)
val PurpleGrey40 = Color(0xFF625b71)
val Pink40 = Color(0xFF7D5260)

/** Dark counterparts of [LightContributionLevels], same order. */
val DarkContributionLevels =
    listOf(
        Color(0xFF161B22),
        Color(0xFF0E4429),
        Color(0xFF006D32),
        Color(0xFF26A641),
        Color(0xFF39D353),
    )
