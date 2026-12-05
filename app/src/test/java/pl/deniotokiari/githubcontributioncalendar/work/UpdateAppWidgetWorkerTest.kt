package pl.deniotokiari.githubcontributioncalendar.work

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.analytics.AppAnalytics
import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.core.misc.Logger
import pl.deniotokiari.githubcontributioncalendar.domain.model.Count
import pl.deniotokiari.githubcontributioncalendar.domain.model.DomainError
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.UpdateAllWidgetsUseCase
import java.util.concurrent.TimeUnit

class UpdateAppWidgetWorkerTest {

    private val updateAllWidgetsUseCase: UpdateAllWidgetsUseCase = mockk()
    private val appAnalytics: AppAnalytics = mockk(relaxed = true)
    private val logger: Logger = mockk(relaxed = true)

    private val worker = UpdateAppWidgetWorker(
        context = mockk(relaxed = true),
        updateAllWidgetsUseCase = updateAllWidgetsUseCase,
        appAnalytics = appAnalytics,
        logger = logger,
        parameters = mockk<WorkerParameters>(relaxed = true),
    )

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
    }

    @After
    fun tearDown() {
        unmockkStatic(Log::class)
    }

    @Test
    fun `given widgets update, when the worker runs, then the updated count is tracked and the work succeeds`() =
        runTest {
            // Given
            coEvery { updateAllWidgetsUseCase(Unit) } returns Success(Count(3))

            // When
            val result = worker.doWork()

            // Then
            assertEquals(ListenableWorker.Result.success(), result)
            verify { appAnalytics.trackAllWidgetsUpdate(count = 3, time = any()) }
        }

    @Test
    fun `given the update fails, when the worker runs, then the error is logged, zero tracked and the work still succeeds`() =
        runTest {
            // Given
            val failure = IllegalStateException("offline")
            coEvery { updateAllWidgetsUseCase(Unit) } returns Failed(DomainError(failure))

            // When
            val result = worker.doWork()

            // Then
            assertEquals(ListenableWorker.Result.success(), result)
            verify { logger.error(failure) }
            verify { appAnalytics.trackAllWidgetsUpdate(count = 0, time = any()) }
        }

    @Test
    fun `given an interval in hours, when start, then a unique periodic job replaces the old one with a network constraint`() {
        // Given
        val workManager: WorkManager = mockk(relaxed = true)
        val request = slot<PeriodicWorkRequest>()

        // When
        UpdateAppWidgetWorker.start(workManager, repeatInterval = 6)

        // Then
        verify {
            workManager.enqueueUniquePeriodicWork("UpdateAppWidgetWorker", ExistingPeriodicWorkPolicy.UPDATE, capture(request))
        }
        val spec = request.captured.workSpec
        assertEquals(UpdateAppWidgetWorker::class.java.name, spec.workerClassName)
        assertEquals(TimeUnit.HOURS.toMillis(6), spec.intervalDuration)
        assertEquals(TimeUnit.MINUTES.toMillis(15), spec.initialDelay)
        assertEquals(NetworkType.CONNECTED, spec.constraints.requiredNetworkType)
        assertEquals(BackoffPolicy.LINEAR, spec.backoffPolicy)
    }
}
