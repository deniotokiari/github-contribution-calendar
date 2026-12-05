package pl.deniotokiari.githubcontributioncalendar.analytics

import android.os.Bundle
import com.google.firebase.analytics.FirebaseAnalytics
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.runs
import io.mockk.unmockkConstructor
import io.mockk.verify
import org.junit.After
import org.junit.Before
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.data.model.BlockSize

class FirebaseAnalyticsImplTest {

    private val firebaseAnalytics: FirebaseAnalytics = mockk(relaxed = true)
    private val analytics = FirebaseAnalyticsImpl(firebaseAnalytics)

    @Before
    fun setUp() {
        mockkConstructor(Bundle::class)
        every { anyConstructed<Bundle>().putInt(any(), any()) } just runs
        every { anyConstructed<Bundle>().putString(any(), any()) } just runs
        every { anyConstructed<Bundle>().putFloat(any(), any()) } just runs
        every { anyConstructed<Bundle>().putBoolean(any(), any()) } just runs
        every { anyConstructed<Bundle>().putLong(any(), any()) } just runs
    }

    @After
    fun tearDown() {
        unmockkConstructor(Bundle::class)
    }

    @Test
    fun `given values of every supported type, when track, then each is put into the bundle with its type`() {
        // When
        analytics.track(
            "event",
            mapOf("int" to 1, "string" to "s", "float" to 1.5f, "boolean" to true, "long" to 2L),
        )

        // Then
        verify {
            anyConstructed<Bundle>().putInt("int", 1)
            anyConstructed<Bundle>().putString("string", "s")
            anyConstructed<Bundle>().putFloat("float", 1.5f)
            anyConstructed<Bundle>().putBoolean("boolean", true)
            anyConstructed<Bundle>().putLong("long", 2L)
            firebaseAnalytics.logEvent("event", any())
        }
    }

    @Test
    fun `given a value class value, when track, then it is silently dropped`() {
        // BUG #21: widget_update sends BlockSize/Padding/Opacity, which no branch handles.
        // Expect putInt("block_size", 30) once fixed.

        // When
        analytics.track("widget_update", mapOf("block_size" to BlockSize(30)))

        // Then
        verify(exactly = 0) { anyConstructed<Bundle>().putInt(any(), any()) }
        verify { firebaseAnalytics.logEvent("widget_update", any()) }
    }
}
