@file:OptIn(ExperimentalCoroutinesApi::class)

package pl.deniotokiari.githubcontributioncalendar.testutil

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import pl.deniotokiari.githubcontributioncalendar.core.AppDispatchers

/**
 * Replaces Dispatchers.Main (used by viewModelScope) with [dispatcher]. Pass [dispatchers] to
 * ViewModels and `runTest(dispatcher)` so all coroutines share one virtual clock.
 */
class MainDispatcherRule(
    val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    val dispatchers = AppDispatchers(background = dispatcher)

    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}
