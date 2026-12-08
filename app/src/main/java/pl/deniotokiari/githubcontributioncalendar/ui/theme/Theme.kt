package pl.deniotokiari.githubcontributioncalendar.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Accent is Material's primary: sliders, focus, spinners and text buttons use it.
// The green primary button and contribution levels live in [AppColors].
internal val LightColorScheme =
    lightColorScheme(
        primary = LightTokens.accent,
        onPrimary = OnPrimaryButton,
        secondary = LightTokens.accent,
        onSecondary = OnPrimaryButton,
        background = LightTokens.background,
        onBackground = LightTokens.textPrimary,
        surface = LightTokens.background,
        onSurface = LightTokens.textPrimary,
        surfaceVariant = LightTokens.surfaceSubtle,
        onSurfaceVariant = LightTokens.textSecondary,
        surfaceContainerLowest = LightTokens.background,
        surfaceContainerLow = LightTokens.background,
        surfaceContainer = LightTokens.background,
        surfaceContainerHigh = LightTokens.background,
        surfaceContainerHighest = LightTokens.surfaceSubtle,
        surfaceTint = Color.Transparent,
        outline = LightTokens.border,
        outlineVariant = LightTokens.border,
        error = LightTokens.danger,
        onError = OnPrimaryButton,
    )

internal val DarkColorScheme =
    darkColorScheme(
        primary = DarkTokens.accent,
        onPrimary = DarkTokens.background,
        secondary = DarkTokens.accent,
        onSecondary = DarkTokens.background,
        background = DarkTokens.background,
        onBackground = DarkTokens.textPrimary,
        surface = DarkTokens.background,
        onSurface = DarkTokens.textPrimary,
        surfaceVariant = DarkTokens.surfaceSubtle,
        onSurfaceVariant = DarkTokens.textSecondary,
        surfaceContainerLowest = DarkTokens.background,
        surfaceContainerLow = DarkTokens.background,
        surfaceContainer = DarkTokens.surfaceSubtle,
        // Dialogs use surfaceContainerHigh: the spec's dark dialog surface.
        surfaceContainerHigh = DarkTokens.surfaceSubtle,
        surfaceContainerHighest = DarkTokens.surfaceSubtle,
        surfaceTint = Color.Transparent,
        outline = DarkTokens.border,
        outlineVariant = DarkTokens.border,
        error = DarkTokens.danger,
        onError = DarkTokens.background,
    )

/** 6dp for buttons, text fields and dialogs (design/v17/DESIGN.md, section 4). */
internal val AppShapes =
    Shapes(
        extraSmall = RoundedCornerShape(AppRadius.control),
        small = RoundedCornerShape(AppRadius.control),
        medium = RoundedCornerShape(AppRadius.control),
        large = RoundedCornerShape(AppRadius.control),
        extraLarge = RoundedCornerShape(AppRadius.control),
    )

/** Colors with no Material slot. */
@Immutable
data class AppColors(
    val primaryButton: Color,
    val onPrimaryButton: Color,
    val contributionLevels: List<Color>,
)

internal val LightAppColors =
    AppColors(
        primaryButton = LightTokens.primaryButton,
        onPrimaryButton = OnPrimaryButton,
        contributionLevels = LightContributionLevels,
    )

internal val DarkAppColors =
    AppColors(
        primaryButton = DarkTokens.primaryButton,
        onPrimaryButton = OnPrimaryButton,
        contributionLevels = DarkContributionLevels,
    )

val LocalAppColors = staticCompositionLocalOf { LightAppColors }

object AppTheme {
    val colors: AppColors
        @Composable
        @ReadOnlyComposable
        get() = LocalAppColors.current
}

/** App theme. Dynamic color is off: the palette is fixed by the design spec. */
@Composable
fun GitHubContributionCalendarTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalAppColors provides if (darkTheme) DarkAppColors else LightAppColors) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
            typography = Typography,
            shapes = AppShapes,
            content = content,
        )
    }
}
