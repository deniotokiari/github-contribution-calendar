@file:OptIn(ExperimentalCoroutinesApi::class)

package pl.deniotokiari.githubcontributioncalendar.ui.viewmodel

import android.os.PowerManager
import androidx.glance.GlanceId
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.impl.utils.futures.SettableFuture
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.PackageName
import pl.deniotokiari.githubcontributioncalendar.analytics.AppAnalytics
import pl.deniotokiari.githubcontributioncalendar.core.ApplicationScope
import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetId
import pl.deniotokiari.githubcontributioncalendar.data.repository.AppConfigurationRepository
import pl.deniotokiari.githubcontributioncalendar.data.repository.WidgetRepository
import pl.deniotokiari.githubcontributioncalendar.domain.model.DomainError
import pl.deniotokiari.githubcontributioncalendar.domain.model.WidgetIdentifiers
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.SetUpWidgetUseCase
import pl.deniotokiari.githubcontributioncalendar.testutil.MainDispatcherRule

class AppWidgetConfigurationViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val powerManager: PowerManager = mockk()
    private val appAnalytics: AppAnalytics = mockk(relaxed = true)
    private val workManager: WorkManager =
        mockk<WorkManager>(relaxed = true).also {
            // No scheduled work yet: a relaxed mock's future would never complete.
            every { it.getWorkInfosForUniqueWork(any()) } returns
                SettableFuture.create<List<WorkInfo>>().also { future -> future.set(emptyList()) }
        }
    private val appConfigurationRepository: AppConfigurationRepository = mockk()
    private val setUpWidgetUseCase: SetUpWidgetUseCase = mockk()
    private val widgetRepository: WidgetRepository = mockk()

    private val packageName = PackageName("pl.deniotokiari.commitgrid")
    private val identifiers = WidgetIdentifiers(UserName("octo"), WidgetId(12))

    private fun TestScope.createViewModel(
        powerManager: PowerManager? = this@AppWidgetConfigurationViewModelTest.powerManager,
    ) = AppWidgetConfigurationViewModel(
        powerManager = powerManager,
        packageName = packageName,
        appAnalytics = appAnalytics,
        workManager = workManager,
        appConfigurationRepository = appConfigurationRepository,
        setUpWidgetUseCase = setUpWidgetUseCase,
        applicationScope = ApplicationScope(this),
        widgetRepository = widgetRepository,
    )

    @Test
    fun `given the app is exempt from battery optimizations, when checked and tracked, then true is reported`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            every { powerManager.isIgnoringBatteryOptimizations(packageName.value) } returns true
            val viewModel = createViewModel()

            // When
            val ignoring = viewModel.isIgnoringBatteryOptimizations()
            viewModel.trackIsIgnoringBatteryOptimizations()

            // Then
            assertTrue(ignoring)
            verify { appAnalytics.trackIsIgnoringBatteryOptimizations(true) }
        }

    @Test
    fun `given no PowerManager, when checked, then false is reported`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            val viewModel = createViewModel(powerManager = null)

            // Then
            assertFalse(viewModel.isIgnoringBatteryOptimizations())
        }

    @Test
    fun `given a new widget, when set up, then the widget is set up, the worker scheduled and the add tracked`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            coEvery { setUpWidgetUseCase(identifiers) } returns Success(Unit)
            every { appConfigurationRepository.getUpdateInterval() } returns Success(6L)
            val viewModel = createViewModel()

            // When
            viewModel.setUpWidget(widgetId = 12, userName = "octo")
            advanceUntilIdle()

            // Then
            coVerify { setUpWidgetUseCase(identifiers) }
            verify {
                workManager.enqueueUniquePeriodicWork(
                    "UpdateAppWidgetWorker",
                    ExistingPeriodicWorkPolicy.UPDATE,
                    match { it.workSpec.intervalDuration == 6 * 60 * 60 * 1000L },
                )
            }
            verify { appAnalytics.trackWidgetAdd("octo") }
        }

    @Test
    fun `given the setup fails, when set up, then the worker is still scheduled and the add tracked`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given: current behavior, the setup result is ignored.
            coEvery { setUpWidgetUseCase(identifiers) } returns Failed(DomainError(IllegalStateException("offline")))
            every { appConfigurationRepository.getUpdateInterval() } returns Success(6L)
            val viewModel = createViewModel()

            // When
            viewModel.setUpWidget(widgetId = 12, userName = "octo")
            advanceUntilIdle()

            // Then
            verify { workManager.enqueueUniquePeriodicWork(any(), any(), any()) }
            verify { appAnalytics.trackWidgetAdd("octo") }
        }

    @Test
    fun `given the update interval can't be read, when set up, then no worker is scheduled but the add is tracked`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            coEvery { setUpWidgetUseCase(identifiers) } returns Success(Unit)
            every { appConfigurationRepository.getUpdateInterval() } returns
                Failed(DataError(IllegalStateException("no config")))
            val viewModel = createViewModel()

            // When
            viewModel.setUpWidget(widgetId = 12, userName = "octo")
            advanceUntilIdle()

            // Then
            verify(exactly = 0) { workManager.enqueueUniquePeriodicWork(any(), any(), any()) }
            verify { appAnalytics.trackWidgetAdd("octo") }
        }

    @Test
    fun `given a placed widget, when the current user is read, then its user name is returned`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            val glanceId: GlanceId = mockk()
            coEvery { widgetRepository.getGlanceId(WidgetId(12)) } returns Success(glanceId)
            coEvery { widgetRepository.getUserName(glanceId) } returns Success(UserName("octo"))

            // Then
            assertEquals("octo", createViewModel().currentUserName(12))
        }

    @Test
    fun `given a new widget without identity, when the current user is read, then it is empty`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            val glanceId: GlanceId = mockk()
            coEvery { widgetRepository.getGlanceId(WidgetId(12)) } returns Success(glanceId)
            coEvery { widgetRepository.getUserName(glanceId) } returns Failed(DataError(IllegalStateException("none")))

            // Then
            assertEquals("", createViewModel().currentUserName(12))
        }
}
