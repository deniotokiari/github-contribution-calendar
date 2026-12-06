package pl.deniotokiari.githubcontributioncalendar.data.datasource

import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.FirebaseRemoteConfigSettings
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.BuildConfig

class FirebaseAppConfigurationRemoteDataSourceTest {
    private val defaults = slot<Map<String, Any>>()
    private val remoteConfig =
        mockk<FirebaseRemoteConfig>(relaxed = true) {
            every { setDefaultsAsync(capture(defaults)) } returns mockk(relaxed = true)
        }

    @Test
    fun `given a new data source, when created, then in-app defaults are registered and a fetch starts`() {
        // When
        FirebaseAppConfigurationRemoteDataSource(remoteConfig)

        // Then
        assertEquals(1L, defaults.captured["years"])
        assertEquals(6L, defaults.captured["repeat_interval"])
        assertEquals("https://api.github.com/graphql", defaults.captured["github_url"])
        assertFalse(defaults.captured.containsKey("github_token"))
        verify { remoteConfig.fetchAndActivate() }
    }

    @Test
    fun `given a new data source, when created, then the minimum fetch interval is set and the fetch timeout is left at its default`() {
        // Given
        val settings = slot<FirebaseRemoteConfigSettings>()
        every { remoteConfig.setConfigSettingsAsync(capture(settings)) } returns mockk(relaxed = true)

        // When
        FirebaseAppConfigurationRemoteDataSource(remoteConfig)

        // Then
        val expected = if (BuildConfig.DEBUG) 0L else 3600L
        assertEquals(expected, settings.captured.minimumFetchIntervalInSeconds)
        assertEquals(60L, settings.captured.fetchTimeoutInSeconds)
    }

    @Test
    fun `given remote values, when read, then each getter returns its key`() {
        // Given
        every { remoteConfig.getLong("years") } returns 3L
        every { remoteConfig.getLong("repeat_interval") } returns 12L
        every { remoteConfig.getString("support_email") } returns "support@example.com"
        every { remoteConfig.getString("github_token") } returns "secret"
        every { remoteConfig.getString("github_url") } returns "https://example.com/graphql"
        val dataSource = FirebaseAppConfigurationRemoteDataSource(remoteConfig)

        // Then
        assertEquals(3, dataSource.getYears())
        assertEquals(12L, dataSource.getRepeatInterval())
        assertEquals("support@example.com", dataSource.getSupportEmail())
        assertEquals("secret", dataSource.getGitHubToken())
        assertEquals("https://example.com/graphql", dataSource.getGitHubUrl())
    }
}
