package pl.deniotokiari.githubcontributioncalendar.ui.compose

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import org.koin.compose.viewmodel.koinViewModel
import pl.deniotokiari.githubcontributioncalendar.R
import pl.deniotokiari.githubcontributioncalendar.core.LocalNavController
import pl.deniotokiari.githubcontributioncalendar.ui.navigation.AboutRoute
import pl.deniotokiari.githubcontributioncalendar.ui.navigation.UserRoute
import pl.deniotokiari.githubcontributioncalendar.ui.navigation.safeNavigate
import pl.deniotokiari.githubcontributioncalendar.ui.theme.AppSpacing
import pl.deniotokiari.githubcontributioncalendar.ui.theme.AppTheme
import pl.deniotokiari.githubcontributioncalendar.ui.viewmodel.HomeViewModel
import pl.deniotokiari.githubcontributioncalendar.ui.viewmodel.HomeViewModel.UiState.Empty.items
import pl.deniotokiari.githubcontributioncalendar.ui.widget.AppWidgetReceiver

@Composable
fun HomeScreen() {
    val viewModel: HomeViewModel = koinViewModel()
    val navController = LocalNavController.current
    val context = LocalContext.current

    val uiState by viewModel.uiState.collectAsState()

    HomeContent(
        uiState = uiState,
        onAddWidgetClick = { addWidget(context) },
        onStartActionClick = { navController.safeNavigate(AboutRoute) },
        onEndActionClick = { addWidget(context) },
        onRefresh = { viewModel.refreshUsersContributions() },
        onWidgetClick = { user, widgetId ->
            navController.safeNavigate(UserRoute(user = user, widgetId = widgetId))
        },
    )
}

@Composable
private fun HomeEmpty(onAddWidgetClick: () -> Unit) =
    Button(
        onClick = { onAddWidgetClick() },
        shape = MaterialTheme.shapes.small,
        colors =
            ButtonDefaults.buttonColors(
                containerColor = AppTheme.colors.primaryButton,
                contentColor = AppTheme.colors.onPrimaryButton,
            ),
    ) {
        // Decorative: the button's text already says "Add widget".
        Icon(
            imageVector = Icons.Filled.Add,
            contentDescription = null,
        )

        Spacer(modifier = Modifier.width(AppSpacing.labelToGrid))

        Text(text = stringResource(id = R.string.add_widget))
    }

@Composable
private fun HomeItems(
    uiState: HomeViewModel.UiState.Content,
    onRefresh: () -> Unit,
    onWidgetClick: (String, Int) -> Unit,
) {
    val pullToRefreshState = rememberPullToRefreshState()
    val items = remember(uiState) { uiState.items }
    val contributionsByWidget = remember(items) { items.associate { it.widgetId to it.contributions } }

    PullToRefreshBox(
        isRefreshing = uiState.refreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize(),
        state = pullToRefreshState,
        contentAlignment = Alignment.Center,
        indicator = {
            if (items.isNotEmpty()) {
                PullToRefreshDefaults.Indicator(
                    state = pullToRefreshState,
                    isRefreshing = uiState.refreshing,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            }
        },
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding =
                WindowInsets.safeDrawing
                    .only(WindowInsetsSides.Bottom)
                    .add(WindowInsets(top = AppSpacing.screenPadding))
                    .asPaddingValues(),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.homeItemGap),
        ) {
            items(items, key = { it.widgetId }) { (userName, widgetId, config, _) ->
                val colors =
                    remember(contributionsByWidget[widgetId]) {
                        contributionsByWidget.getValue(widgetId).asIntColors()
                    }

                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clickable(
                                onClickLabel = stringResource(id = R.string.open_widget_action),
                                role = Role.Button,
                            ) { onWidgetClick(userName, widgetId) },
                ) {
                    Text(
                        text = userName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Spacer(modifier = Modifier.height(AppSpacing.labelToGrid))

                    ContributionWidget(
                        user = userName,
                        colors = colors,
                        config = config,
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeContent(
    uiState: HomeViewModel.UiState,
    onAddWidgetClick: () -> Unit,
    onStartActionClick: () -> Unit,
    onEndActionClick: () -> Unit,
    onRefresh: () -> Unit,
    onWidgetClick: (String, Int) -> Unit,
) = AppTopBar(
    title = stringResource(id = R.string.app_name),
    startAction = {
        IconButton(onClick = { onStartActionClick() }) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = stringResource(id = R.string.about_button_description),
            )
        }
    },
    endAction = {
        IconButton(
            modifier = Modifier.align(Alignment.CenterEnd),
            onClick = { onEndActionClick() },
        ) {
            Icon(
                imageVector = Icons.Outlined.Add,
                contentDescription = stringResource(id = R.string.add_widget_button_description),
            )
        }
    },
) {
    when (uiState) {
        is HomeViewModel.UiState.Content ->
            HomeItems(
                uiState = uiState,
                onRefresh = onRefresh,
                onWidgetClick = onWidgetClick,
            )

        HomeViewModel.UiState.Empty ->
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                HomeEmpty(onAddWidgetClick = onAddWidgetClick)
            }

        HomeViewModel.UiState.Loading ->
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                val loading = stringResource(id = R.string.loading)
                CircularProgressIndicator(modifier = Modifier.semantics { contentDescription = loading })
            }
    }
}

private fun addWidget(context: Context) {
    val manager = AppWidgetManager.getInstance(context)

    if (manager.isRequestPinAppWidgetSupported) {
        manager.requestPinAppWidget(
            ComponentName(context, AppWidgetReceiver::class.java),
            null,
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, AppWidgetReceiver::class.java).apply {
                    action = AppWidgetReceiver.ACTION_CONFIGURE_LATEST
                },
                // Mutable on purpose: the system adds EXTRA_APPWIDGET_ID to this callback. The
                // intent is explicit (targets our receiver), so mutability is safe.
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            ),
        )
    } else {
        Toast.makeText(context, R.string.add_widget_on_home_screen, Toast.LENGTH_LONG).show()
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeScreenLoadingPreview() =
    HomeContent(
        uiState = HomeViewModel.UiState.Loading,
        onAddWidgetClick = {},
        onStartActionClick = {},
        onEndActionClick = {},
        onRefresh = {},
        onWidgetClick = { _, _ -> },
    )

@Preview(showBackground = true)
@Composable
private fun HomeScreenEmptyPreview() =
    HomeContent(
        uiState = HomeViewModel.UiState.Empty,
        onAddWidgetClick = {},
        onStartActionClick = {},
        onEndActionClick = {},
        onRefresh = {},
        onWidgetClick = { _, _ -> },
    )
