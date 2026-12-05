package pl.deniotokiari.githubcontributioncalendar.testutil

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import io.mockk.coEvery
import io.mockk.every
import kotlinx.coroutines.flow.flowOf

/** Makes [DataStore.data] emit [preferences] once. */
fun DataStore<Preferences>.givenStored(preferences: Preferences) {
    every { data } returns flowOf(preferences)
}

/**
 * Runs every `edit { }` (which calls [DataStore.updateData]) against [current] and returns a getter
 * for the preferences the last edit produced.
 */
fun DataStore<Preferences>.givenEditsApplyTo(current: Preferences = emptyPreferences()): () -> Preferences {
    var written: Preferences? = null
    coEvery { updateData(any()) } coAnswers {
        firstArg<suspend (Preferences) -> Preferences>().invoke(current).also { written = it }
    }
    return { checkNotNull(written) { "no edit happened" } }
}
