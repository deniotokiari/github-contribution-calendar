package pl.deniotokiari.githubcontributioncalendar.ui.compose

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import pl.deniotokiari.githubcontributioncalendar.R
import pl.deniotokiari.githubcontributioncalendar.core.AppDispatchers
import pl.deniotokiari.githubcontributioncalendar.core.successOrNull
import pl.deniotokiari.githubcontributioncalendar.data.datasource.AndroidBitmapDataSource
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.repository.AndroidBitmapRepository
import pl.deniotokiari.githubcontributioncalendar.data.repository.BitmapRepository
import pl.deniotokiari.githubcontributioncalendar.ui.theme.AppSizes
import pl.deniotokiari.githubcontributioncalendar.ui.theme.AppSpacing
import pl.deniotokiari.githubcontributioncalendar.ui.theme.ContributionPalette

@Composable
fun ContributionWidget(
    user: String,
    colors: List<Int>,
    config: WidgetConfiguration,
    modifier: Modifier = Modifier,
    contentDescription: String =
        pluralStringResource(
            id = R.plurals.blocks_description_for,
            count = colors.size,
            user,
            ContributionPalette.activeDays(colors),
            colors.size,
        ),
    onClicked: ((String) -> Unit)? = null,
    content: (@Composable BoxScope.() -> Unit)? = null,
    bitmapRepository: BitmapRepository = koinInject(),
    dispatchers: AppDispatchers = koinInject(),
) {
    var size: IntSize by remember(user) { mutableStateOf(IntSize.Zero) }
    val dark = isSystemInDarkTheme()
    val themedColors = remember(colors, dark) { ContributionPalette.forTheme(colors, dark) }

    Box(
        modifier =
            modifier
                .padding(vertical = AppSpacing.xs)
                .fillMaxWidth()
                .height(AppSizes.gridHeight)
                .onGloballyPositioned {
                    if (it.size != IntSize.Zero) {
                        size = it.size
                    }
                }.let {
                    if (onClicked != null) {
                        it.clickable { onClicked(user) }
                    } else {
                        it
                    }
                },
    ) {
        if (size == IntSize.Zero) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else if (colors.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = stringResource(id = R.string.no_data_for, user))
            }

            content?.invoke(this)
        } else {
            val width = size.width
            val height = size.height
            val bitmap by produceState<Bitmap?>(
                initialValue = null,
                width,
                height,
                themedColors,
                config,
            ) {
                value = withContext(dispatchers.background) {
                    bitmapRepository
                        .getBitmap(
                            width = width,
                            height = height,
                            padding = config.padding.value,
                            colors = themedColors,
                            opacity = config.opacity.value,
                            blockSize = config.blockSize.value,
                        ).successOrNull()
                } ?: value
            }

            bitmap?.let {
                Image(
                    bitmap = it.asImageBitmap(),
                    contentDescription = contentDescription,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            content?.invoke(this)
        }
    }
}

@Preview(showBackground = false)
@Composable
fun ContributionWidgetLoadingPreview() =
    ContributionWidget(
        user = "deniotokiari",
        colors = listOf(),
        config = WidgetConfiguration.default(),
        modifier = Modifier,
        onClicked = {},
        content = {},
        bitmapRepository = AndroidBitmapRepository(AndroidBitmapDataSource()),
        dispatchers = AppDispatchers(),
    )

@Preview(showBackground = false)
@Composable
fun ContributionWidgetColorsPreview() =
    Box {
        fun generate(): List<Int> =
            run {
                val list = mutableListOf<Int>()

                repeat(1000) {
                    listOf(
                        Color.BLACK,
                        Color.DKGRAY,
                        Color.GRAY,
                        Color.LTGRAY,
                        Color.WHITE,
                        Color.RED,
                        Color.GREEN,
                        Color.BLUE,
                        Color.YELLOW,
                        Color.CYAN,
                        Color.MAGENTA,
                    ).random().let(list::add)
                }

                list
            }

        var colors by remember { mutableStateOf(generate()) }

        ContributionWidget(
            user = "deniotokiari",
            colors = colors,
            config = WidgetConfiguration.default(),
            modifier = Modifier,
            onClicked = {
                colors = generate()
            },
            content = {},
            bitmapRepository = AndroidBitmapRepository(AndroidBitmapDataSource()),
            dispatchers = AppDispatchers(),
        )
    }
