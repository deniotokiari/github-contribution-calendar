package pl.deniotokiari.githubcontributioncalendar.ui.golden

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import pl.deniotokiari.githubcontributioncalendar.data.model.Contributions
import pl.deniotokiari.githubcontributioncalendar.testutil.Fixtures
import pl.deniotokiari.githubcontributioncalendar.testutil.ScenarioSeeder
import pl.deniotokiari.githubcontributioncalendar.testutil.TestWidgets
import pl.deniotokiari.githubcontributioncalendar.testutil.assertGolden
import pl.deniotokiari.githubcontributioncalendar.testutil.renderWidgetBitmap

/** Golden screenshots of every widget state, light and dark. Re-record with scripts/record-goldens.sh. */
@RunWith(AndroidJUnit4::class)
class WidgetGoldenTest {
    private val seeder = ScenarioSeeder(InstrumentationRegistry.getInstrumentation().targetContext)

    @Test
    fun dataLight() = data(night = false)

    @Test
    fun dataDark() = data(night = true)

    @Test
    fun emptyLight() = empty(night = false)

    @Test
    fun emptyDark() = empty(night = true)

    @Test
    fun failingLight() = failing(night = false)

    @Test
    fun failingDark() = failing(night = true)

    @Test
    fun unconfiguredLight() = unconfigured(night = false)

    @Test
    fun unconfiguredDark() = unconfigured(night = true)

    @Test
    fun loadingLight() = loading(night = false)

    @Test
    fun loadingDark() = loading(night = true)

    @Test
    fun smallDataLight() = data(night = false, size = SMALL, area = "widget_small_data")

    @Test
    fun smallDataDark() = data(night = true, size = SMALL, area = "widget_small_data")

    private fun data(
        night: Boolean,
        size: DpSize = DEFAULT,
        area: String = "widget_data",
    ) = runBlocking {
        seeder.widget(Fixtures.USER_WITH_DATA, TestWidgets.WITH_DATA, Contributions(Fixtures.COLORS))
        assertGolden(name(area, night), renderWidgetBitmap(TestWidgets.WITH_DATA, size, night))
    }

    private fun empty(night: Boolean) =
        runBlocking {
            seeder.widget(Fixtures.USER_EMPTY, TestWidgets.EMPTY, Contributions(emptyList()))
            assertGolden(name("widget_empty", night), renderWidgetBitmap(TestWidgets.EMPTY, night = night))
        }

    private fun failing(night: Boolean) =
        runBlocking {
            seeder.widget(Fixtures.USER_FAILING, TestWidgets.FAILING, contributions = null)
            assertGolden(name("widget_failing", night), renderWidgetBitmap(TestWidgets.FAILING, night = night))
        }

    private fun unconfigured(night: Boolean) =
        runBlocking {
            assertGolden(
                name("widget_unconfigured", night),
                renderWidgetBitmap(TestWidgets.UNCONFIGURED, night = night),
            )
        }

    private fun loading(night: Boolean) =
        runBlocking {
            seeder.widget(Fixtures.USER_WITH_DATA, TestWidgets.LOADING, contributions = null, configured = false)
            assertGolden(name("widget_loading", night), renderWidgetBitmap(TestWidgets.LOADING, night = night))
        }

    private fun name(
        area: String,
        night: Boolean,
    ) = "${area}_${if (night) "dark" else "light"}"

    private companion object {
        val DEFAULT = DpSize(300.dp, 150.dp)
        val SMALL = DpSize(110.dp, 110.dp)
    }
}
