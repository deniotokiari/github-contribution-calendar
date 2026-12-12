package pl.deniotokiari.githubcontributioncalendar.ui.theme

import androidx.compose.ui.graphics.toArgb

/**
 * The API returns contribution colors from the light palette only. In dark mode each light level is
 * swapped for its dark counterpart; any other color (e.g. a seasonal palette) is kept as it is.
 */
object ContributionPalette {
    private val lightToDark: Map<Int, Int> =
        LightContributionLevels
            .map { it.toArgb() }
            .zip(DarkContributionLevels.map { it.toArgb() })
            .toMap()

    private val noContributions: Int = LightContributionLevels.first().toArgb()

    /** Days with at least one contribution: blocks of any color but the light palette's empty level. */
    fun activeDays(colors: List<Int>): Int = colors.count { it != noContributions }

    fun forTheme(
        colors: List<Int>,
        dark: Boolean,
    ): List<Int> = if (dark) colors.map { lightToDark[it] ?: it } else colors
}
