package pl.deniotokiari.githubcontributioncalendar.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import pl.deniotokiari.githubcontributioncalendar.R

val Inter =
    FontFamily(
        Font(R.font.inter_regular, FontWeight.Normal),
        Font(R.font.inter_semibold, FontWeight.SemiBold),
    )

private fun style(
    size: Int,
    lineHeight: Int,
    weight: FontWeight,
) = TextStyle(
    fontFamily = Inter,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = 0.sp,
)

/**
 * Design tokens (design/v17/DESIGN.md, section 3) mapped onto Material slots:
 * - title 20/28 600 → titleLarge (top bar title)
 * - label 14/20 600 → titleSmall (slider labels, username above a grid)
 * - body 16/24 400 → bodyLarge, and labelLarge so Material buttons use it
 * - body-sm 14/20 400 → bodyMedium (widget messages)
 * - caption 12/16 400 → bodySmall (version line)
 */
val Typography =
    Typography(
        titleLarge = style(20, 28, FontWeight.SemiBold),
        titleMedium = style(16, 24, FontWeight.SemiBold),
        titleSmall = style(14, 20, FontWeight.SemiBold),
        bodyLarge = style(16, 24, FontWeight.Normal),
        bodyMedium = style(14, 20, FontWeight.Normal).copy(fontSize = AppTextSize.bodySmall),
        bodySmall = style(12, 16, FontWeight.Normal),
        labelLarge = style(16, 24, FontWeight.Normal),
        labelMedium = style(14, 20, FontWeight.Normal),
        labelSmall = style(12, 16, FontWeight.Normal),
    )
