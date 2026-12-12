package pl.deniotokiari.githubcontributioncalendar.ui.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Build
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceComposable
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.CircularProgressIndicator
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.color.ColorProvider
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.fillMaxSize
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import kotlinx.coroutines.flow.map
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import org.koin.core.component.inject
import pl.deniotokiari.githubcontributioncalendar.R
import pl.deniotokiari.githubcontributioncalendar.analytics.AppAnalytics
import pl.deniotokiari.githubcontributioncalendar.core.fold
import pl.deniotokiari.githubcontributioncalendar.core.misc.Logger
import pl.deniotokiari.githubcontributioncalendar.core.px
import pl.deniotokiari.githubcontributioncalendar.core.successOrNull
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetId
import pl.deniotokiari.githubcontributioncalendar.data.repository.BitmapRepository
import pl.deniotokiari.githubcontributioncalendar.data.repository.ContributionsRepository
import pl.deniotokiari.githubcontributioncalendar.data.repository.WidgetRepository
import pl.deniotokiari.githubcontributioncalendar.domain.model.WidgetIdentifiers
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.RefreshContributionsUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.RemoveWidgetDataUseCase
import pl.deniotokiari.githubcontributioncalendar.ui.activity.AppWidgetConfigurationActivity
import pl.deniotokiari.githubcontributioncalendar.ui.activity.MainActivity
import pl.deniotokiari.githubcontributioncalendar.ui.theme.AppTextSize
import pl.deniotokiari.githubcontributioncalendar.ui.theme.ContributionPalette
import pl.deniotokiari.githubcontributioncalendar.ui.theme.DarkTokens
import pl.deniotokiari.githubcontributioncalendar.ui.theme.LightTokens
import kotlin.math.roundToInt

class AppWidget :
    GlanceAppWidget(
        errorUiLayout = R.layout.widget_error,
    ),
    KoinComponent {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun onDelete(
        context: Context,
        glanceId: GlanceId,
    ) {
        val prefs = getAppWidgetState<Preferences>(context, glanceId)
        val username = prefs[USER_NAME_KEY]
        val widgetId = prefs[WIDGET_ID_KEY]

        if (username != null && widgetId != null) {
            val removeWidgetDataUseCase: RemoveWidgetDataUseCase by inject()

            removeWidgetDataUseCase(
                WidgetIdentifiers(
                    userName = UserName(username),
                    widgetId = WidgetId(widgetId),
                ),
            )

            get<AppAnalytics>().trackWidgetRemove(username)
        }

        super.onDelete(context, glanceId)
    }

    @GlanceComposable
    @Composable
    private fun Loading() {
        Box(
            modifier = GlanceModifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(color = ColorProvider(day = LightTokens.accent, night = DarkTokens.accent))
        }
    }

    @GlanceComposable
    @Composable
    private fun Empty(userName: String) {
        Box(
            modifier =
                GlanceModifier
                    .fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = glanceString(id = R.string.no_data_for, userName),
                style = messageStyle,
            )
        }
    }

    @GlanceComposable
    @Composable
    private fun SetUp(
        context: Context,
        glanceId: GlanceId,
    ) {
        // Glance copies action parameters into the intent extras by key name.
        val params =
            actionParametersOf(
                ActionParameters.Key<Int>(AppWidgetManager.EXTRA_APPWIDGET_ID) to
                    GlanceAppWidgetManager(context).getAppWidgetId(glanceId),
            )

        Box(
            modifier =
                GlanceModifier
                    .fillMaxSize()
                    .clickable(
                        actionStartActivity(
                            ComponentName(context, AppWidgetConfigurationActivity::class.java),
                            params,
                        ),
                    ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = glanceString(id = R.string.widget_tap_to_set_up),
                style = messageStyle,
            )
        }
    }

    @GlanceComposable
    @Composable
    private fun TooSmall() {
        Box(
            modifier =
                GlanceModifier
                    .fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = glanceString(id = R.string.widget_error),
                style = messageStyle,
            )
        }
    }

    @GlanceComposable
    @Composable
    private fun LoadFailed(userName: String) {
        Box(
            modifier =
                GlanceModifier
                    .fillMaxSize()
                    .clickable(
                        actionRunCallback<RetryLoadActionCallback>(
                            parameters = actionParametersOf(DESTINATION_USER_KEY to userName),
                        ),
                    ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = glanceString(id = R.string.load_failed_retry, userName),
                style = messageStyle,
            )
        }
    }

    /**
     * The grid is one bitmap, so its colors are fixed when it's drawn, and nothing re-renders the
     * widget when the system theme changes. On API 31+ both the light and the dark bitmap go to the
     * host, which picks one by its own night mode. Older hosts get the palette of the current theme.
     */
    @GlanceComposable
    @Composable
    private fun Content(
        userName: String,
        widgetId: Int,
        config: WidgetConfiguration,
        colors: List<Int>,
        activeDays: Int,
        bitmapRepository: BitmapRepository,
    ) {
        val blockSize = config.blockSize
        val padding = config.padding
        val size = LocalSize.current
        val width =
            size.width.value
                .roundToInt()
                .px
        val height =
            size.height.value
                .roundToInt()
                .px
        val hasBlocks =
            bitmapRepository
                .getMetaData(
                    width = width,
                    height = height,
                    blockSize = blockSize.value,
                    colorsSize = colors.size,
                ).successOrNull()
                ?.let { it.blocksCount > 0 } == true
        val context = LocalContext.current
        val dayNight = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

        fun draw(dark: Boolean): Bitmap? =
            if (hasBlocks) {
                bitmapRepository
                    .getBitmap(
                        width = width,
                        height = height,
                        colors = ContributionPalette.forTheme(colors, dark),
                        blockSize = blockSize.value,
                        padding = padding.value,
                        opacity = config.opacity.value,
                    ).successOrNull()
            } else {
                null
            }

        val night = context.isNightMode()
        val bitmap =
            remember(hasBlocks, width, height, colors, blockSize, padding, config.opacity, night, dayNight) {
                draw(dark = if (dayNight) false else night)
            }
        val darkBitmap =
            remember(hasBlocks, width, height, colors, blockSize, padding, config.opacity, dayNight) {
                if (dayNight) draw(dark = true) else null
            }

        if (bitmap == null || (dayNight && darkBitmap == null)) {
            // Data is present (the caller checked), so a retry can't help: the widget is too small
            // or the bitmap can't be built.
            TooSmall()

            return
        }

        val description =
            glanceString(
                id = R.string.widget_blocks_summary,
                userName,
                activeDays,
                colors.size,
            )
        val modifier =
            GlanceModifier
                .fillMaxSize()
                .clickable(
                    actionStartActivity<MainActivity>(
                        parameters =
                            actionParametersOf(
                                DESTINATION_USER_KEY to userName,
                                DESTINATION_WIDGET_ID_KEY to widgetId,
                            ),
                    ),
                )

        if (darkBitmap != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            AndroidRemoteViews(
                remoteViews = dayNightGrid(context, light = bitmap, dark = darkBitmap, description = description),
                modifier = modifier,
            )
        } else {
            Image(
                provider = ImageProvider(bitmap),
                contentDescription = description,
                modifier = modifier,
            )
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun dayNightGrid(
        context: Context,
        light: Bitmap,
        dark: Bitmap,
        description: String,
    ): RemoteViews =
        RemoteViews(context.packageName, R.layout.widget_grid).apply {
            setIcon(
                R.id.widget_grid_image,
                "setImageIcon",
                Icon.createWithBitmap(light),
                Icon.createWithBitmap(dark),
            )
            setContentDescription(R.id.widget_grid_image, description)
        }

    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        // Glance keeps a session alive after provideGlance, and `update` then only recomposes it without
        // calling provideGlance again. So the identity, config and contributions are read inside the
        // composition (state and Flows), never captured here.
        provideContent {
            val prefs = currentState<Preferences>()
            val username = prefs[USER_NAME_KEY]
            val widgetId = prefs[WIDGET_ID_KEY]

            if (username == null) {
                // Not configured yet (e.g. the configuration activity start was blocked).
                SetUp(context = context, glanceId = id)
            } else if (widgetId == null) {
                Loading()
            } else {
                Configured(username = username, widgetId = widgetId)
            }
        }
    }

    @GlanceComposable
    @Composable
    private fun Configured(
        username: String,
        widgetId: Int,
    ) {
        val widgetRepository: WidgetRepository = get()
        val contributionsRepository: ContributionsRepository = get()
        val configFlow =
            remember(username, widgetId) {
                widgetRepository
                    .configuration(UserName(username), WidgetId(widgetId))
                    .map { Loaded(it.successOrNull()) }
            }
        val contributionsFlow =
            remember(username) {
                contributionsRepository
                    .contributions(UserName(username))
                    .map { Loaded(it.successOrNull()) }
            }
        // null until the first DataStore read; a Loaded then holds the value or null when it's missing.
        val loadedConfig by configFlow.collectAsState(initial = null)
        val loadedContributions by contributionsFlow.collectAsState(initial = null)
        val config = loadedConfig?.value
        val contributions = loadedContributions?.value
        val colors = remember(contributions) { contributions?.asIntColors().orEmpty() }

        if (loadedContributions == null || config == null) {
            Loading()
        } else if (contributions == null) {
            // The user is known but the last fetch failed, so there are no colors yet.
            LoadFailed(userName = username)
        } else if (contributions.colors.isEmpty()) {
            Empty(userName = username)
        } else {
            Content(
                userName = username,
                widgetId = widgetId,
                config = config,
                // Light-palette API colors; Content maps them per theme.
                colors = colors,
                activeDays = remember(colors) { ContributionPalette.activeDays(colors) },
                bitmapRepository = get(),
            )
        }
    }

    private class Loaded<T>(
        val value: T?,
    )

    companion object {
        val USER_NAME_KEY = stringPreferencesKey("username")
        val WIDGET_ID_KEY = intPreferencesKey("widgetId")

        const val DESTINATION_USER = "DESTINATION_USER"
        const val DESTINATION_WIDGET_ID = "DESTINATION_WIDGET_ID"
        val DESTINATION_USER_KEY = ActionParameters.Key<String>(DESTINATION_USER)
        val DESTINATION_WIDGET_ID_KEY = ActionParameters.Key<Int>(DESTINATION_WIDGET_ID)
    }
}

class RetryLoadActionCallback :
    ActionCallback,
    KoinComponent {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val userName = parameters[AppWidget.DESTINATION_USER_KEY] ?: return
        val updateWidgetContributionUseCase: RefreshContributionsUseCase by inject()
        val logger: Logger by inject()

        updateWidgetContributionUseCase(setOf(UserName(userName))).fold(
            success = {},
            failed = { error -> logger.error(error.throwable) },
        )
    }
}

// Compose UI's stringResource reads Compose UI's LocalContext/LocalResources, which Glance doesn't
// provide: inside a Glance composition it throws and the widget shows its errorUiLayout.
@GlanceComposable
@Composable
private fun glanceString(
    @StringRes id: Int,
    vararg formatArgs: Any,
): String = LocalContext.current.getString(id, *formatArgs)

// Widget messages: body-sm in the system theme's primary text color, straight on the wallpaper.
private val messageStyle =
    TextStyle(
        color = ColorProvider(day = LightTokens.textPrimary, night = DarkTokens.textPrimary),
        fontSize = AppTextSize.bodySmall,
        textAlign = TextAlign.Center,
    )

private fun Context.isNightMode(): Boolean =
    resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
