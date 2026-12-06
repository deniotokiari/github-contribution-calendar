package pl.deniotokiari.githubcontributioncalendar.ui

import androidx.lifecycle.Lifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.ui.navigation.AboutRoute
import pl.deniotokiari.githubcontributioncalendar.ui.navigation.safeNavigate
import pl.deniotokiari.githubcontributioncalendar.ui.navigation.safeNavigateUp

class SafeNavigationTest {
    private fun entry(state: Lifecycle.State): NavBackStackEntry {
        val lifecycle = mockk<Lifecycle> { every { currentState } returns state }
        return mockk { every { this@mockk.lifecycle } returns lifecycle }
    }

    private fun controller(
        state: Lifecycle.State?,
        hasPrevious: Boolean = true,
    ): NavController =
        mockk(relaxed = true) {
            every { currentBackStackEntry } returns state?.let { entry(it) }
            every { previousBackStackEntry } returns if (hasPrevious) mockk() else null
        }

    @Test
    fun `navigates when resumed`() {
        val nav = controller(Lifecycle.State.RESUMED)
        nav.safeNavigate(AboutRoute)
        verify(exactly = 1) { nav.navigate(AboutRoute) }
    }

    @Test
    fun `ignores navigation while transitioning`() {
        val nav = controller(Lifecycle.State.STARTED)
        nav.safeNavigate(AboutRoute)
        verify(exactly = 0) { nav.navigate(any<AboutRoute>()) }
    }

    @Test
    fun `ignores navigation without current entry`() {
        val nav = controller(null)
        nav.safeNavigate(AboutRoute)
        verify(exactly = 0) { nav.navigate(any<AboutRoute>()) }
    }

    @Test
    fun `pops when resumed`() {
        val nav = controller(Lifecycle.State.RESUMED)
        nav.safeNavigateUp()
        verify(exactly = 1) { nav.popBackStack() }
    }

    @Test
    fun `ignores back while transitioning`() {
        val nav = controller(Lifecycle.State.STARTED)
        nav.safeNavigateUp()
        verify(exactly = 0) { nav.popBackStack() }
    }

    @Test
    fun `ignores back on root destination`() {
        val nav = controller(Lifecycle.State.RESUMED, hasPrevious = false)
        nav.safeNavigateUp()
        verify(exactly = 0) { nav.popBackStack() }
    }
}
