package pl.deniotokiari.githubcontributioncalendar.analytics

import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.data.model.BlockSize
import pl.deniotokiari.githubcontributioncalendar.data.model.Opacity
import pl.deniotokiari.githubcontributioncalendar.data.model.Padding
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetConfiguration

/** Event names and keys are a contract with the Firebase dashboards: a rename here breaks reporting. */
class AppAnalyticsTest {

    private val analytics: Analytics = mockk(relaxed = true)
    private val appAnalytics = AppAnalytics(analytics)

    @Test
    fun `given a user, when trackWidgetAdd, then widget_add is sent with the user`() {
        // When
        appAnalytics.trackWidgetAdd("octo")

        // Then
        verify { analytics.track("widget_add", mapOf("user" to "octo")) }
    }

    @Test
    fun `given a user, when trackWidgetRemove, then widget_remove is sent with the user`() {
        // When
        appAnalytics.trackWidgetRemove("octo")

        // Then
        verify { analytics.track("widget_remove", mapOf("user" to "octo")) }
    }

    @Test
    fun `given a configuration, when trackWidgetConfigUpdate, then widget_update is sent with the user and config`() {
        // Given
        val config = WidgetConfiguration(padding = Padding(5), opacity = Opacity(80), blockSize = BlockSize(30))

        // When
        appAnalytics.trackWidgetConfigUpdate("octo", config)

        // Then
        verify {
            analytics.track(
                "widget_update",
                mapOf(
                    "user" to "octo",
                    "block_size" to config.blockSize,
                    "padding" to config.padding,
                    "opacity" to config.opacity,
                ),
            )
        }
    }

    @Test
    fun `given a widget count, when trackHomeRefresh, then refresh_home is sent with the size`() {
        // When
        appAnalytics.trackHomeRefresh(5)

        // Then
        verify { analytics.track("refresh_home", mapOf("size" to 5)) }
    }

    @Test
    fun `given a user, when trackUserRefresh, then refresh_user is sent with the user`() {
        // When
        appAnalytics.trackUserRefresh("octo")

        // Then
        verify { analytics.track("refresh_user", mapOf("user" to "octo")) }
    }

    @Test
    fun `given the home screen, when trackHomeView, then view_home is sent without values`() {
        // When
        appAnalytics.trackHomeView()

        // Then
        verify { analytics.track("view_home", emptyMap()) }
    }

    @Test
    fun `given a user, when trackUserView, then view_user is sent with the user`() {
        // When
        appAnalytics.trackUserView("octo")

        // Then
        verify { analytics.track("view_user", mapOf("user" to "octo")) }
    }

    @Test
    fun `given the about screen, when trackAboutView, then view_about is sent without values`() {
        // When
        appAnalytics.trackAboutView()

        // Then
        verify { analytics.track("view_about", emptyMap()) }
    }

    @Test
    fun `given a support email click, when trackOpenSupportEmail, then support_email is sent`() {
        // When
        appAnalytics.trackOpenSupportEmail()

        // Then
        verify { analytics.track("support_email", emptyMap()) }
    }

    @Test
    fun `given a failed support email click, when trackOpenSupportEmailFailed, then support_email_failed is sent`() {
        // When
        appAnalytics.trackOpenSupportEmailFailed()

        // Then
        verify { analytics.track("support_email_failed", emptyMap()) }
    }

    @Test
    fun `given a battery state, when trackIsIgnoringBatteryOptimizations, then it is sent as ignoring`() {
        // When
        appAnalytics.trackIsIgnoringBatteryOptimizations(true)

        // Then
        verify { analytics.track("is_ignoring_battery_optimizations", mapOf("ignoring" to true)) }
    }

    @Test
    fun `given a count and time, when trackAllWidgetsUpdate, then all_widgets_update is sent with both`() {
        // Given
        val count: Int = 5
        val time: Long = 1000L

        // When
        appAnalytics.trackAllWidgetsUpdate(count, time)

        // Then
        verify { analytics.track("all_widgets_update", mapOf("count" to count, "time" to time)) }
    }
}
