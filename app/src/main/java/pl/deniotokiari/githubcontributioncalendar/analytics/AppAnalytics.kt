package pl.deniotokiari.githubcontributioncalendar.analytics

import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetConfiguration

class AppAnalytics(
    private val analytics: Analytics
) {
    fun trackWidgetAdd(userName: String) {
        analytics.track("widget_add", mapOf("user" to userName))
    }

    fun trackWidgetRemove(userName: String) {
        analytics.track("widget_remove", mapOf("user" to userName))
    }

    fun trackWidgetConfigUpdate(userName: String, config: WidgetConfiguration) {
        analytics.track(
            "widget_update",
            mapOf(
                "user" to userName,
                "block_size" to config.blockSize.value,
                "padding" to config.padding.value,
                "opacity" to config.opacity.value
            )
        )
    }

    fun trackHomeRefresh(size: Int) {
        analytics.track("refresh_home", mapOf("size" to size))
    }

    fun trackUserRefresh(user: String) {
        analytics.track("refresh_user", mapOf("user" to user))
    }

    fun trackHomeView() {
        analytics.track("view_home", mapOf())
    }

    fun trackUserView(user: String) {
        analytics.track("view_user", mapOf("user" to user))
    }

    fun trackAboutView() {
        analytics.track("view_about", mapOf())
    }

    fun trackOpenSupportEmail() {
        analytics.track("support_email", mapOf())
    }

    fun trackOpenSupportEmailFailed() {
        analytics.track("support_email_failed", mapOf())
    }

    fun trackIsIgnoringBatteryOptimizations(value: Boolean) {
        analytics.track("is_ignoring_battery_optimizations", mapOf("ignoring" to value))
    }

    fun trackAllWidgetsUpdate(count: Int, time: Long) {
        analytics.track("all_widgets_update", mapOf("count" to count, "time" to time))
    }
}