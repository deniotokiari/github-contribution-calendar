package pl.deniotokiari.githubcontributioncalendar.data.datasource

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.core.misc.Logger
import pl.deniotokiari.githubcontributioncalendar.data.model.Contributions
import pl.deniotokiari.githubcontributioncalendar.data.model.UserContributions
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.testutil.givenEditsApplyTo
import pl.deniotokiari.githubcontributioncalendar.testutil.givenStored

class GitHubLocalDataSourceTest {
    private val dataStore: DataStore<Preferences> = mockk()
    private val logger: Logger = mockk(relaxed = true)
    private val dataSource = GitHubLocalDataSource(dataStore, logger)

    private val octoKey = stringPreferencesKey("octo")
    private val monaKey = stringPreferencesKey("mona")

    @Test
    fun `given two cached users, when allContributions, then each user is paired with its colors`() =
        runTest {
            // Given
            dataStore.givenStored(preferencesOf(octoKey to "#aaaaaa,#bbbbbb", monaKey to "#cccccc"))

            // When
            val result = dataSource.allContributions().first()

            // Then
            assertEquals(
                setOf(
                    UserContributions(UserName("octo"), Contributions(listOf("#aaaaaa", "#bbbbbb"))),
                    UserContributions(UserName("mona"), Contributions(listOf("#cccccc"))),
                ),
                (result as Success).value.toSet(),
            )
        }

    @Test
    fun `given one malformed entry, when allContributions, then valid entries are returned and the bad one is logged`() =
        runTest {
            // Given
            dataStore.givenStored(preferencesOf(octoKey to "#aaaaaa,#bbbbbb", intPreferencesKey("mona") to 5))

            // When
            val result = dataSource.allContributions().first()

            // Then
            assertEquals(
                listOf(UserContributions(UserName("octo"), Contributions(listOf("#aaaaaa", "#bbbbbb")))),
                (result as Success).value,
            )
            verify(exactly = 1) { logger.error(any()) }
        }

    @Test
    fun `given a cached user, when contributions, then the colors are returned`() =
        runTest {
            // Given
            dataStore.givenStored(preferencesOf(octoKey to "#aaaaaa,#bbbbbb"))

            // When
            val result = dataSource.contributions(UserName("octo")).first()

            // Then
            assertEquals(Success(Contributions(listOf("#aaaaaa", "#bbbbbb"))), result)
        }

    @Test
    fun `given another user write, when contributions, then the flow does not re-emit`() =
        runTest {
            // Given
            every { dataStore.data } returns
                flowOf(
                    preferencesOf(octoKey to "#aaaaaa"),
                    preferencesOf(octoKey to "#aaaaaa", monaKey to "#cccccc"),
                    preferencesOf(octoKey to "#bbbbbb", monaKey to "#cccccc"),
                )

            // When
            val result = dataSource.contributions(UserName("octo")).toList()

            // Then
            assertEquals(
                listOf(Success(Contributions(listOf("#aaaaaa"))), Success(Contributions(listOf("#bbbbbb")))),
                result,
            )
        }

    @Test
    fun `given an uncached user, when contributions, then a DataError is returned`() =
        runTest {
            // Given
            dataStore.givenStored(preferencesOf(monaKey to "#c"))

            // When
            val result = dataSource.contributions(UserName("octo")).first()

            // Then
            assertTrue(result is Failed)
        }

    @Test
    fun `given contributions, when addContributions, then they are stored comma separated under the user name`() =
        runTest {
            // Given
            val written = dataStore.givenEditsApplyTo(preferencesOf(monaKey to "#c"))

            // When
            val result = dataSource.addContributions(UserName("octo"), Contributions(listOf("#a", "#b")))

            // Then
            assertEquals(Success(Unit), result)
            assertEquals(preferencesOf(monaKey to "#c", octoKey to "#a,#b"), written())
        }

    @Test
    fun `given a cached user, when removeContributions, then only that key is removed`() =
        runTest {
            // Given
            val written = dataStore.givenEditsApplyTo(preferencesOf(octoKey to "#a", monaKey to "#c"))

            // When
            val result = dataSource.removeContributions(UserName("octo"))

            // Then
            assertEquals(Success(Unit), result)
            assertEquals(preferencesOf(monaKey to "#c"), written())
        }

    @Test
    fun `given the store fails to write, when addContributions or removeContributions, then the DataError keeps the exception`() =
        runTest {
            // Given
            val failure = java.io.IOException("disk full")
            coEvery { dataStore.updateData(any()) } throws failure

            // When
            val added = dataSource.addContributions(UserName("octo"), Contributions(listOf("#a")))
            val removed = dataSource.removeContributions(UserName("octo"))

            // Then
            assertSame(failure, (added as Failed).value.throwable)
            assertSame(failure, (removed as Failed).value.throwable)
        }
}
