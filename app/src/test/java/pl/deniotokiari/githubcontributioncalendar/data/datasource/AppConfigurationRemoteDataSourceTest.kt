package pl.deniotokiari.githubcontributioncalendar.data.datasource

import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Test

class AppConfigurationRemoteDataSourceTest {

    @Test
    fun `registers in-app defaults so a first widget has data before the fetch lands`() {
        val defaults = slot<Map<String, Any>>()
        val remoteConfig = mockk<FirebaseRemoteConfig>(relaxed = true)
        every { remoteConfig.setDefaultsAsync(capture(defaults)) } returns mockk(relaxed = true)

        AppConfigurationRemoteDataSource(remoteConfig)

        verify { remoteConfig.setDefaultsAsync(any<Map<String, Any>>()) }
        assertEquals(1L, defaults.captured["years"])
        assertEquals(6L, defaults.captured["repeat_interval"])
    }
}
