package pl.deniotokiari.githubcontributioncalendar.testutil

import androidx.glance.GlanceId
import androidx.glance.appwidget.AppWidgetId
import pl.deniotokiari.githubcontributioncalendar.data.datasource.GlanceIdProvider
import java.util.concurrent.CopyOnWriteArraySet

/** Reports seeded widgets as placed, so ReconcileWidgetsUseCase keeps their configuration. */
class FakeGlanceIdProvider : GlanceIdProvider {
    private val placed = CopyOnWriteArraySet<Int>()

    fun place(widgetId: Int) {
        placed.add(widgetId)
    }

    override suspend fun getGlanceIds(): List<GlanceId> = placed.map { AppWidgetId(it) }

    override fun getGlanceIdBy(appWidgetId: Int): GlanceId = AppWidgetId(appWidgetId)

    override fun getAppWidgetId(glanceId: GlanceId): Int = (glanceId as AppWidgetId).appWidgetId
}
