package pl.deniotokiari.githubcontributioncalendar.ui.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import pl.deniotokiari.githubcontributioncalendar.core.misc.Logger
import pl.deniotokiari.githubcontributioncalendar.ui.activity.AppWidgetConfigurationActivity

class AppWidgetReceiver :
    GlanceAppWidgetReceiver(),
    KoinComponent {
    override val glanceAppWidget: GlanceAppWidget = AppWidget()

    private val logger: Logger by inject()

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        logger.message("AppWidgetReceiver onUpdate => ${appWidgetIds.contentToString()}")

        super.onUpdate(context, appWidgetManager, appWidgetIds)
    }

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        logger.message("AppWidgetReceiver onReceive => ${intent.action}")

        super.onReceive(context, intent)

        when (intent.action) {
            ACTION_CONFIGURE_LATEST -> {
                val widgetId =
                    selectWidgetId(
                        extraId =
                            intent.getIntExtra(
                                AppWidgetManager.EXTRA_APPWIDGET_ID,
                                AppWidgetManager.INVALID_APPWIDGET_ID,
                            ),
                        allIds =
                            AppWidgetManager
                                .getInstance(context)
                                .getAppWidgetIds(ComponentName(context, AppWidgetReceiver::class.java)),
                    )

                if (widgetId != null) {
                    val configIntent = Intent(context, AppWidgetConfigurationActivity::class.java)
                    configIntent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                    configIntent.flags = Intent.FLAG_ACTIVITY_NEW_TASK

                    context.startActivity(configIntent)
                } else {
                    logger.message("AppWidgetReceiver => ACTION_CONFIGURE_LATEST for null widgetId")
                }
            }
        }
    }

    companion object {
        const val ACTION_CONFIGURE_LATEST = "ACTION_CONFIGURE_LATEST"

        /**
         * Prefers the id the system put into the pin callback; only when it's missing falls back
         * to the last known id, which isn't guaranteed to be the newest.
         */
        internal fun selectWidgetId(
            extraId: Int,
            allIds: IntArray,
        ): Int? = if (extraId != AppWidgetManager.INVALID_APPWIDGET_ID) extraId else allIds.lastOrNull()
    }
}
