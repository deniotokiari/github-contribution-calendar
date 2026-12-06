package pl.deniotokiari.githubcontributioncalendar

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.koin.test.KoinTest
import org.koin.test.get
import pl.deniotokiari.githubcontributioncalendar.core.successOrNull
import pl.deniotokiari.githubcontributioncalendar.data.model.Contributions
import pl.deniotokiari.githubcontributioncalendar.data.repository.WidgetRepository
import pl.deniotokiari.githubcontributioncalendar.testutil.Fixtures
import pl.deniotokiari.githubcontributioncalendar.testutil.ScenarioSeeder
import pl.deniotokiari.githubcontributioncalendar.testutil.TestWidgets

/**
 * The two tests run in order; b fails if app data is not cleared between tests. a_ and b_ must run in the
 * same shard in order; with sharding b_ could pass vacuously (never falsely fail).
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class IsolationTest : KoinTest {
    @Test
    fun a_seedsAWidget() =
        runBlocking {
            ScenarioSeeder(InstrumentationRegistry.getInstrumentation().targetContext)
                .widget(Fixtures.USER_WITH_DATA, TestWidgets.WITH_DATA, Contributions(Fixtures.COLORS))
            assertEquals(
                1,
                get<WidgetRepository>()
                    .allConfigurations()
                    .first()
                    .successOrNull()!!
                    .size,
            )
        }

    @Test
    fun b_startsEmpty() =
        runBlocking {
            assertTrue(
                get<WidgetRepository>()
                    .allConfigurations()
                    .first()
                    .successOrNull()!!
                    .isEmpty(),
            )
        }
}
