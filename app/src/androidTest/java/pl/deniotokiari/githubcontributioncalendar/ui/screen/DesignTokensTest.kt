package pl.deniotokiari.githubcontributioncalendar.ui.screen

import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.repository.BitmapRepository
import pl.deniotokiari.githubcontributioncalendar.ui.compose.ContributionWidget
import pl.deniotokiari.githubcontributioncalendar.ui.theme.AppSizes
import pl.deniotokiari.githubcontributioncalendar.ui.theme.AppSpacing
import pl.deniotokiari.githubcontributioncalendar.ui.theme.GitHubContributionCalendarTheme

@RunWith(AndroidJUnit4::class)
class DesignTokensTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun tokensKeepTheirDesignValues() {
        assertEquals(4.dp, AppSpacing.xs)
        assertEquals(8.dp, AppSpacing.sm)
        assertEquals(16.dp, AppSpacing.lg)
        assertEquals(24.dp, AppSpacing.xl)
        assertEquals(110.dp, AppSizes.gridHeight)
    }

    @Test
    fun contributionGridUsesGridHeightToken() {
        compose.setContent {
            GitHubContributionCalendarTheme {
                ContributionWidget(
                    user = "user",
                    colors = emptyList(),
                    config = WidgetConfiguration.default(),
                    modifier = Modifier.testTag("grid"),
                    bitmapRepository = NoBitmapRepository,
                )
            }
        }

        // Vertical padding (xs on each side) sits outside the fixed grid height.
        compose.onNodeWithTag("grid").assertHeightIsEqualTo(AppSizes.gridHeight + AppSpacing.xs * 2)
    }
}

/** Never called: the grid has no colors, so no bitmap is requested. */
private object NoBitmapRepository : BitmapRepository {
    override fun getMetaData(
        width: Int,
        height: Int,
        blockSize: Int,
        colorsSize: Int,
    ) = error("unused")

    override fun getBitmap(
        width: Int,
        height: Int,
        blockSize: Int,
        padding: Int,
        colors: List<Int>,
        opacity: Int,
    ) = error("unused")
}
