package pl.deniotokiari.githubcontributioncalendar.ui.navigation

import androidx.lifecycle.Lifecycle
import androidx.navigation.NavController

/**
 * True when the current destination is fully shown. While it is animating in or out its
 * back stack entry isn't RESUMED, and clicks must be ignored.
 */
fun NavController.isCurrentResumed(): Boolean =
    currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED

/** Navigates only when the current destination is resumed. */
fun <T : Any> NavController.safeNavigate(route: T) {
    if (isCurrentResumed()) navigate(route)
}

/** Goes back only when the current destination is resumed and it isn't the root one. */
fun NavController.safeNavigateUp() {
    if (isCurrentResumed() && previousBackStackEntry != null) popBackStack()
}
