package pl.deniotokiari.githubcontributioncalendar.ui.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.rememberSliderState
import androidx.compose.material3.Text
import androidx.compose.material3.pullrefresh.PullRefreshIndicator
import androidx.compose.material3.pullrefresh.pullRefresh
import androidx.compose.material3.pullrefresh.rememberPullRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import pl.deniotokiari.githubcontributioncalendar.R
import pl.deniotokiari.githubcontributioncalendar.core.LocalNavController
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.ui.viewmodel.UserViewModel
import kotlin.math.roundToInt

@Composable
fun UserScreen(
    user: String,
    widgetId: Int,
    viewModel: UserViewModel = koinViewModel(parameters = { parametersOf(user, widgetId) })
) {
    val uiState by viewModel.uiState.collectAsState()
    val navController = LocalNavController.current
    val pullRefreshState = rememberPullRefreshState(
        refreshing = uiState.refreshing,
        onRefresh = { viewModel.refreshUserContribution() }
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Box(
            modifier = Modifier.fillMaxWidth()
        ) {
            IconButton(onClick = { navController.popBackStack() }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(id = R.string.back_button_description)
                )
            }
            Text(
                text = uiState.userName.value,
                modifier = Modifier.align(Alignment.Center),
                style = TextStyle(
                    fontSize = 18.sp,
                    textAlign = TextAlign.Center
                )
            )
        }

        Box(
            modifier = Modifier
                .pullRefresh(pullRefreshState)
                .fillMaxSize()
        ) {
            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1F),
                ) {
                    item {
                        ContributionWidget(
                            user = uiState.userName.value,
                            colors = uiState.contributions.asIntColors(),
                            config = uiState.config
                        )

                        Text(
                            text = stringResource(id = R.string.block_size),
                            modifier = Modifier.padding(8.dp)
                        )
                        ConfigSlider(
                            value = uiState.config.blockSize.value,
                            range = WidgetConfiguration.BLOCK_SIZE_MIN..WidgetConfiguration.BLOCK_SIZE_MAX,
                            onValueChange = viewModel::updateBlockSize
                        )

                        Text(
                            text = stringResource(id = R.string.padding),
                            modifier = Modifier.padding(8.dp)
                        )
                        ConfigSlider(
                            value = uiState.config.padding.value,
                            range = WidgetConfiguration.PADDING_MIN..WidgetConfiguration.PADDING_MAX,
                            onValueChange = viewModel::updatePadding
                        )

                        Text(
                            text = stringResource(id = R.string.opacity),
                            modifier = Modifier.padding(8.dp)
                        )
                        ConfigSlider(
                            value = uiState.config.opacity.value,
                            range = WidgetConfiguration.OPACITY_MIN..WidgetConfiguration.OPACITY_MAX,
                            onValueChange = viewModel::updateOpacity
                        )
                    }
                }
            }

            PullRefreshIndicator(
                refreshing = uiState.refreshing,
                state = pullRefreshState,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    }
}

/**
 * An integer slider over [range], one step per value. The state follows [value]
 * when it changes from outside (e.g. the config loads), and drags report whole
 * numbers through [onValueChange], only when the whole number changes.
 */
@Composable
private fun ConfigSlider(
    value: Int,
    range: IntRange,
    onValueChange: (Int) -> Unit
) {
    val state = rememberSliderState(
        value = value.toFloat(),
        steps = range.last - range.first - 1,
        trackRange = range.first.toFloat()..range.last.toFloat()
    )

    LaunchedEffect(value) {
        if (state.value.roundToInt() != value) state.value = value.toFloat()
    }

    Slider(
        state = state,
        onValueChange = {
            // Compare with the state, not the captured value: the state is always current,
            // the captured value can lag a frame behind during a fast drag.
            val oldValue = state.value.roundToInt()
            state.value = it
            val newValue = it.roundToInt()
            if (newValue != oldValue) onValueChange(newValue)
        }
    )
}
