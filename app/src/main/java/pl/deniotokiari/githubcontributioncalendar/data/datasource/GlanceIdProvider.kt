package pl.deniotokiari.githubcontributioncalendar.data.datasource

import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import pl.deniotokiari.githubcontributioncalendar.ui.widget.AppWidget

/**
 * The part of [GlanceAppWidgetManager] that [WidgetDataSource] uses. The manager's static initializer
 * needs `android.app.ActivityThread`, so it can't be mocked in JVM unit tests; this interface can.
 */
interface GlanceIdProvider {
    suspend fun getGlanceIds(): List<GlanceId>

    fun getGlanceIdBy(appWidgetId: Int): GlanceId

    fun getAppWidgetId(glanceId: GlanceId): Int
}

class AppWidgetGlanceIdProvider(
    private val glanceAppWidgetManager: GlanceAppWidgetManager,
) : GlanceIdProvider {
    override suspend fun getGlanceIds(): List<GlanceId> = glanceAppWidgetManager.getGlanceIds(AppWidget::class.java)

    override fun getGlanceIdBy(appWidgetId: Int): GlanceId = glanceAppWidgetManager.getGlanceIdBy(appWidgetId)

    override fun getAppWidgetId(glanceId: GlanceId): Int = glanceAppWidgetManager.getAppWidgetId(glanceId)
}
