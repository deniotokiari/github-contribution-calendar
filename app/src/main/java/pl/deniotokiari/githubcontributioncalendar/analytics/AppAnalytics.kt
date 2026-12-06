package pl.deniotokiari.githubcontributioncalendar.analytics

import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetConfiguration

private const val EVENT_ALL_WIDGETS_UPDATE = "all_widgets_update"
private const val EVENT_IS_IGNORING_BATTERY_OPTIMIZATIONS = "is_ignoring_battery_optimizations"
private const val EVENT_REFRESH_HOME = "refresh_home"
private const val EVENT_REFRESH_USER = "refresh_user"
private const val EVENT_SUPPORT_EMAIL = "support_email"
private const val EVENT_SUPPORT_EMAIL_FAILED = "support_email_failed"
private const val EVENT_VIEW_ABOUT = "view_about"
private const val EVENT_VIEW_HOME = "view_home"
private const val EVENT_VIEW_USER = "view_user"
private const val EVENT_WIDGET_ADD = "widget_add"
private const val EVENT_WIDGET_REMOVE = "widget_remove"
private const val EVENT_WIDGET_UPDATE = "widget_update"
private const val PARAM_BLOCK_SIZE = "block_size"
private const val PARAM_COUNT = "count"
private const val PARAM_IGNORING = "ignoring"
private const val PARAM_OPACITY = "opacity"
private const val PARAM_PADDING = "padding"
private const val PARAM_SIZE = "size"
private const val PARAM_TIME = "time"
private const val PARAM_USER = "user"

class AppAnalytics(
    private val analytics: Analytics,
) {
    fun trackWidgetAdd(userName: String) {
        analytics.track(EVENT_WIDGET_ADD, mapOf(PARAM_USER to userName))
    }

    fun trackWidgetRemove(userName: String) {
        analytics.track(EVENT_WIDGET_REMOVE, mapOf(PARAM_USER to userName))
    }

    fun trackWidgetConfigUpdate(
        userName: String,
        config: WidgetConfiguration,
    ) {
        analytics.track(
            EVENT_WIDGET_UPDATE,
            mapOf(
                PARAM_USER to userName,
                PARAM_BLOCK_SIZE to config.blockSize.value,
                PARAM_PADDING to config.padding.value,
                PARAM_OPACITY to config.opacity.value,
            ),
        )
    }

    fun trackHomeRefresh(size: Int) {
        analytics.track(EVENT_REFRESH_HOME, mapOf(PARAM_SIZE to size))
    }

    fun trackUserRefresh(user: String) {
        analytics.track(EVENT_REFRESH_USER, mapOf(PARAM_USER to user))
    }

    fun trackHomeView() {
        analytics.track(EVENT_VIEW_HOME, mapOf())
    }

    fun trackUserView(user: String) {
        analytics.track(EVENT_VIEW_USER, mapOf(PARAM_USER to user))
    }

    fun trackAboutView() {
        analytics.track(EVENT_VIEW_ABOUT, mapOf())
    }

    fun trackOpenSupportEmail() {
        analytics.track(EVENT_SUPPORT_EMAIL, mapOf())
    }

    fun trackOpenSupportEmailFailed() {
        analytics.track(EVENT_SUPPORT_EMAIL_FAILED, mapOf())
    }

    fun trackIsIgnoringBatteryOptimizations(value: Boolean) {
        analytics.track(EVENT_IS_IGNORING_BATTERY_OPTIMIZATIONS, mapOf(PARAM_IGNORING to value))
    }

    fun trackAllWidgetsUpdate(
        count: Int,
        time: Long,
    ) {
        analytics.track(EVENT_ALL_WIDGETS_UPDATE, mapOf(PARAM_COUNT to count, PARAM_TIME to time))
    }
}
