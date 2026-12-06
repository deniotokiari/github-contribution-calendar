package pl.deniotokiari.githubcontributioncalendar.testutil

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.test.KoinTest
import org.koin.test.get
import pl.deniotokiari.githubcontributioncalendar.core.successOrNull
import pl.deniotokiari.githubcontributioncalendar.data.model.Contributions
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.repository.ContributionsRepository
import pl.deniotokiari.githubcontributioncalendar.data.repository.WidgetRepository
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.ReconcileWidgetsUseCase

@RunWith(AndroidJUnit4::class)
class ScenarioSeederTest : KoinTest {
    private val seeder = ScenarioSeeder(InstrumentationRegistry.getInstrumentation().targetContext)

    @Test
    fun seededWidgetSurvivesReconcile() =
        runBlocking {
            seeder.widget(Fixtures.USER_WITH_DATA, TestWidgets.WITH_DATA, Contributions(Fixtures.COLORS))
            assertEquals(0, get<ReconcileWidgetsUseCase>()(Unit).successOrNull()!!.value)
            val stored = get<WidgetRepository>().allConfigurations().first().successOrNull()!!
            assertEquals(listOf(TestWidgets.WITH_DATA), stored.map { it.widgetId.value })
        }

    @Test
    fun seededContributionsAreReadable() =
        runBlocking {
            seeder.widget(Fixtures.USER_EMPTY, TestWidgets.EMPTY, Contributions(emptyList()))
            assertTrue(
                get<ContributionsRepository>()
                    .contributions(UserName(Fixtures.USER_EMPTY))
                    .first()
                    .successOrNull()!!
                    .isEmpty(),
            )
        }
}
