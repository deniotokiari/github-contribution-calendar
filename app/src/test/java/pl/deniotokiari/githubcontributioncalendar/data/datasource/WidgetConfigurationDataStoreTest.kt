package pl.deniotokiari.githubcontributioncalendar.data.datasource

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.core.misc.Logger
import pl.deniotokiari.githubcontributioncalendar.data.model.BlockSize
import pl.deniotokiari.githubcontributioncalendar.data.model.Opacity
import pl.deniotokiari.githubcontributioncalendar.data.model.Padding
import pl.deniotokiari.githubcontributioncalendar.data.model.StoredWidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetId
import pl.deniotokiari.githubcontributioncalendar.testutil.givenEditsApplyTo
import pl.deniotokiari.githubcontributioncalendar.testutil.givenStored

class WidgetConfigurationDataStoreTest {
    private val dataStore: DataStore<Preferences> = mockk()
    private val logger: Logger = mockk(relaxed = true)
    private val store = WidgetConfigurationDataStore(dataStore, logger)

    private val config = WidgetConfiguration(Padding(1), Opacity(120), BlockSize(30))
    private val octo12 = stringPreferencesKey("octo:12")

    @Test
    fun `given configurations keyed user colon id, when allConfigurations, then keys are parsed into user and widget id`() =
        runTest {
            // Given
            dataStore.givenStored(preferencesOf(octo12 to "1:120:30", stringPreferencesKey("mona:7") to "2:255:40"))

            // When
            val result = store.allConfigurations().first()

            // Then
            assertEquals(
                setOf(
                    StoredWidgetConfiguration(UserName("octo"), WidgetId(12), config),
                    StoredWidgetConfiguration(UserName("mona"), WidgetId(7), WidgetConfiguration.default()),
                ),
                (result as Success).value.toSet(),
            )
        }

    @Test
    fun `given a key with a non-numeric widget id, when allConfigurations, then valid entries are returned and the bad one is logged`() =
        runTest {
            // Given
            dataStore.givenStored(preferencesOf(octo12 to "1:120:30", stringPreferencesKey("mona:abc") to "2:255:40"))

            // When
            val result = store.allConfigurations().first()

            // Then
            assertEquals(
                listOf(StoredWidgetConfiguration(UserName("octo"), WidgetId(12), config)),
                (result as Success).value,
            )
            verify { logger.error(match { it.message.orEmpty().startsWith("Invalid widget id: abc") }) }
        }

    @Test
    fun `given a malformed value, when allConfigurations, then valid entries are returned and the bad one is logged`() =
        runTest {
            // Given
            dataStore.givenStored(preferencesOf(octo12 to "1:120:30", stringPreferencesKey("mona:7") to "garbage"))

            // When
            val result = store.allConfigurations().first()

            // Then
            assertEquals(
                listOf(StoredWidgetConfiguration(UserName("octo"), WidgetId(12), config)),
                (result as Success).value,
            )
            verify(exactly = 1) { logger.error(any()) }
        }

    @Test
    fun `given a stored configuration, when configuration, then it is parsed`() =
        runTest {
            // Given
            dataStore.givenStored(preferencesOf(octo12 to "1:120:30"))

            // When
            val result = store.configuration(UserName("octo"), WidgetId(12)).first()

            // Then
            assertEquals(Success(config), result)
        }

    @Test
    fun `given no stored configuration, when configuration, then a DataError is returned`() =
        runTest {
            // Given
            dataStore.givenStored(preferencesOf(octo12 to "1:120:30"))

            // When
            val result = store.configuration(UserName("octo"), WidgetId(13)).first()

            // Then
            assertTrue(result is Failed)
        }

    @Test
    fun `given a configuration, when addConfiguration, then it is stored under user colon id`() =
        runTest {
            // Given
            val written = dataStore.givenEditsApplyTo()

            // When
            val result = store.addConfiguration(UserName("octo"), WidgetId(12), config)

            // Then
            assertEquals(Success(Unit), result)
            assertEquals(preferencesOf(octo12 to "1:120:30"), written())
        }

    @Test
    fun `given two widgets of one user, when removeConfiguration, then only that widget's key is removed`() =
        runTest {
            // Given
            val octo13 = stringPreferencesKey("octo:13")
            val written = dataStore.givenEditsApplyTo(preferencesOf(octo12 to "1:120:30", octo13 to "2:255:40"))

            // When
            val result = store.removeConfiguration(UserName("octo"), WidgetId(12))

            // Then
            assertEquals(Success(Unit), result)
            assertEquals(preferencesOf(octo13 to "2:255:40"), written())
        }

    @Test
    fun `given the store fails to write, when addConfiguration or removeConfiguration, then the DataError keeps the exception`() =
        runTest {
            // Given
            val failure = java.io.IOException("disk full")
            coEvery { dataStore.updateData(any()) } throws failure

            // When
            val added = store.addConfiguration(UserName("octo"), WidgetId(12), config)
            val removed = store.removeConfiguration(UserName("octo"), WidgetId(12))

            // Then
            assertSame(failure, (added as Failed).value.throwable)
            assertSame(failure, (removed as Failed).value.throwable)
        }

    @Test
    fun `given nothing, when defaultConfiguration, then it is the model default`() {
        // Then
        assertEquals(WidgetConfiguration.default(), store.defaultConfiguration())
    }
}
