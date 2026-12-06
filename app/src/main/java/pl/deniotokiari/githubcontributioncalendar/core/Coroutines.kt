package pl.deniotokiari.githubcontributioncalendar.core

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

/** Dispatchers for ViewModel background work, injected so tests can pass a test dispatcher. */
class AppDispatchers(
    val background: CoroutineDispatcher = Dispatchers.Default,
)

/** App-wide scope for work that must outlive a screen, such as finishing widget setup after the activity closes. */
class ApplicationScope(
    scope: CoroutineScope,
) : CoroutineScope by scope
