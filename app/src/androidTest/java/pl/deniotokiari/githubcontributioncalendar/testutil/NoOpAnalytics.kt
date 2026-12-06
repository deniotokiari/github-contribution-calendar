package pl.deniotokiari.githubcontributioncalendar.testutil

import pl.deniotokiari.githubcontributioncalendar.analytics.Analytics

object NoOpAnalytics : Analytics {
    override fun track(
        name: String,
        values: Map<String, Any>,
    ) = Unit
}
