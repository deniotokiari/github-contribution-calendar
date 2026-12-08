package pl.deniotokiari.githubcontributioncalendar.ui.theme

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Spacing, size and radius tokens (design/v17/DESIGN.md, section 4). Plain constants so Glance can use them too. */
object AppSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp

    /** Screen side padding. */
    val screenPadding = lg

    /** Gap between widget items on Home. */
    val homeItemGap = xl

    /** Gap between a label and its grid. */
    val labelToGrid = sm
}

object AppSizes {
    val gridHeight = 110.dp
    val buttonHeight = 40.dp
    val elevation = 2.dp
}

object AppRadius {
    val control = 6.dp
    val gridCell = 2.dp
}

/** body-sm (14/20), shared by [Typography] and the widget message. */
object AppTextSize {
    val bodySmall = 14.sp
}
