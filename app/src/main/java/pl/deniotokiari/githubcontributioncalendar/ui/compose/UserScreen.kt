package pl.deniotokiari.githubcontributioncalendar.ui.compose

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import pl.deniotokiari.githubcontributioncalendar.R
import pl.deniotokiari.githubcontributioncalendar.core.LocalNavController
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.ui.navigation.safeNavigateUp
import pl.deniotokiari.githubcontributioncalendar.ui.theme.AppSpacing
import pl.deniotokiari.githubcontributioncalendar.ui.viewmodel.UserViewModel
import kotlin.math.roundToInt

@Composable
fun UserScreen(
    user: String,
    widgetId: Int,
    viewModel: UserViewModel = koinViewModel(parameters = { parametersOf(user, widgetId) }),
) {
    val uiState by viewModel.uiState.collectAsState()
    val navController = LocalNavController.current

    AppTopBar(
        title = uiState.userName.value,
        startAction = {
            IconButton(onClick = { navController.safeNavigateUp() }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(id = R.string.back_button_description),
                )
            }
        },
    ) {
        PullToRefreshBox(
            isRefreshing = uiState.refreshing,
            onRefresh = { viewModel.refreshUserContribution() },
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .weight(1F),
                    contentPadding = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom).asPaddingValues(),
                ) {
                    item {
                        val colors = remember(uiState.contributions) { uiState.contributions.asIntColors() }

                        ContributionWidget(
                            user = uiState.userName.value,
                            colors = colors,
                            config = uiState.config,
                        )

                        val blockSize = stringResource(id = R.string.block_size)
                        ConfigLabel(text = blockSize)
                        ConfigSlider(
                            label = blockSize,
                            value = uiState.config.blockSize.value,
                            range = WidgetConfiguration.BLOCK_SIZE_MIN..WidgetConfiguration.BLOCK_SIZE_MAX,
                            onValueChange = viewModel::updateBlockSize,
                        )

                        val padding = stringResource(id = R.string.padding)
                        ConfigLabel(text = padding)
                        ConfigSlider(
                            label = padding,
                            value = uiState.config.padding.value,
                            range = WidgetConfiguration.PADDING_MIN..WidgetConfiguration.PADDING_MAX,
                            onValueChange = viewModel::updatePadding,
                        )

                        val opacity = stringResource(id = R.string.opacity)
                        ConfigLabel(text = opacity)
                        ConfigSlider(
                            label = opacity,
                            value = uiState.config.opacity.value,
                            range = WidgetConfiguration.OPACITY_MIN..WidgetConfiguration.OPACITY_MAX,
                            onValueChange = viewModel::updateOpacity,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConfigLabel(text: String) =
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(top = AppSpacing.xl, bottom = AppSpacing.sm),
    )

/**
 * An integer slider over [range], one step per value. The state follows [value]
 * when it changes from outside (e.g. the config loads), and drags report whole
 * numbers through [onValueChange], only when the whole number changes. TalkBack reads [label]
 * and the whole number, not a percentage of the range.
 */
@Composable
private fun ConfigSlider(
    label: String,
    value: Int,
    range: IntRange,
    onValueChange: (Int) -> Unit,
) {
    val state =
        rememberSliderState(
            value = value.toFloat(),
            steps = range.last - range.first - 1,
            trackRange = range.first.toFloat()..range.last.toFloat(),
        )

    LaunchedEffect(value) {
        if (state.value.roundToInt() != value) state.value = value.toFloat()
    }

    Slider(
        state = state,
        modifier =
            Modifier.semantics {
                contentDescription = label
                stateDescription = value.toString()
            },
        colors =
            SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.outline,
                activeTickColor = MaterialTheme.colorScheme.onPrimary,
                inactiveTickColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        onValueChange = {
            // Compare with the state, not the captured value: the state is always current,
            // the captured value can lag a frame behind during a fast drag.
            val oldValue = state.value.roundToInt()
            state.value = it
            val newValue = it.roundToInt()
            if (newValue != oldValue) onValueChange(newValue)
        },
    )
}
