package pl.deniotokiari.githubcontributioncalendar.testutil

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.test.KoinTest
import org.koin.test.get
import pl.deniotokiari.githubcontributioncalendar.analytics.Analytics
import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.successOrNull
import pl.deniotokiari.githubcontributioncalendar.data.datasource.AppConfigurationRemoteDataSource
import pl.deniotokiari.githubcontributioncalendar.data.datasource.GitHubRemoteDataSource
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.Year

@RunWith(AndroidJUnit4::class)
class FakesTest : KoinTest {
    @Test
    fun configFakeIsBoundAndNeverReachesTheNetwork() {
        val config = get<AppConfigurationRemoteDataSource>()
        assertTrue(config is FakeAppConfigurationRemoteDataSource)
        assertEquals("", config.getGitHubToken())
        assertEquals("http://127.0.0.1:9/graphql", config.getGitHubUrl())
        assertEquals(Fixtures.SUPPORT_EMAIL, config.getSupportEmail())
    }

    @Test
    fun gitHubFakeIsBound() =
        runBlocking {
            val source = get<GitHubRemoteDataSource>()
            assertTrue(source is FakeGitHubRemoteDataSource)
            val ranges = source.getDateRangesFor(Year(1)).successOrNull()!!
            assertEquals(
                Fixtures.COLORS,
                source.getUserContributions(UserName(Fixtures.USER_WITH_DATA), ranges).successOrNull()!!.colors,
            )
            assertTrue(
                source.getUserContributions(UserName(Fixtures.USER_EMPTY), ranges).successOrNull()!!.isEmpty(),
            )
            assertTrue(source.getUserContributions(UserName(Fixtures.USER_FAILING), ranges) is Failed)
        }

    @Test
    fun analyticsIsNoOp() {
        assertSame(NoOpAnalytics, get<Analytics>())
    }
}
