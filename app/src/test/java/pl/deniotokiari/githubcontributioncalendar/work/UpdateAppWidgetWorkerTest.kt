package pl.deniotokiari.githubcontributioncalendar.work

import androidx.work.BackoffPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.impl.utils.futures.SettableFuture
import com.apollographql.apollo.exception.ApolloHttpException
import com.apollographql.apollo.exception.ApolloNetworkException
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.analytics.AppAnalytics
import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.core.misc.Logger
import pl.deniotokiari.githubcontributioncalendar.domain.model.Count
import pl.deniotokiari.githubcontributioncalendar.domain.model.DomainError
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.RefreshContributionsUseCase
import java.io.IOException
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeUnit

class UpdateAppWidgetWorkerTest {
    private val refreshContributionsUseCase: RefreshContributionsUseCase = mockk()
    private val appAnalytics: AppAnalytics = mockk(relaxed = true)
    private val logger: Logger = mockk(relaxed = true)

    private val parameters = mockk<WorkerParameters>(relaxed = true)

    private val worker =
        UpdateAppWidgetWorker(
            context = mockk(relaxed = true),
            refreshContributionsUseCase = refreshContributionsUseCase,
            appAnalytics = appAnalytics,
            logger = logger,
            parameters = parameters,
        )

    @Test
    fun `given widgets update, when the worker runs, then the updated count is tracked and the work succeeds`() =
        runTest {
            // Given
            coEvery { refreshContributionsUseCase(null) } returns Success(Count(3))

            // When
            val result = worker.doWork()

            // Then
            assertEquals(ListenableWorker.Result.success(), result)
            verify { appAnalytics.trackAllWidgetsUpdate(count = 3, time = any()) }
        }

    @Test
    fun `given the update fails, when the worker runs, then the error is logged, zero tracked and the work is retried`() =
        runTest {
            // Given
            val failure = java.io.IOException("offline")
            coEvery { refreshContributionsUseCase(null) } returns Failed(DomainError(failure))
            every { parameters.runAttemptCount } returns 0

            // When
            val result = worker.doWork()

            // Then
            assertEquals(ListenableWorker.Result.retry(), result)
            verify { logger.error(failure) }
            verify { appAnalytics.trackAllWidgetsUpdate(count = 0, time = any()) }
        }

    @Test
    fun `given the update keeps failing, when the attempt cap is reached, then the work succeeds instead of retrying`() =
        runTest {
            // Given
            coEvery { refreshContributionsUseCase(null) } returns Failed(DomainError(java.io.IOException("offline")))
            every { parameters.runAttemptCount } returns 2
            assertEquals(ListenableWorker.Result.retry(), worker.doWork())
            every { parameters.runAttemptCount } returns 3

            // When
            val result = worker.doWork()

            // Then
            assertEquals(ListenableWorker.Result.success(), result)
        }

    @Test
    fun `given an interval in hours, when start, then a unique periodic job replaces the old one with a network constraint`() =
        runTest {
            // Given
            val workManager: WorkManager = mockk(relaxed = true)
            every { workManager.getWorkInfosForUniqueWork("UpdateAppWidgetWorker") } returns futureOf(emptyList())
            val request = slot<PeriodicWorkRequest>()

            // When
            UpdateAppWidgetWorker.start(workManager, repeatInterval = 6, logger = logger)

            // Then
            verify {
                workManager.enqueueUniquePeriodicWork(
                    "UpdateAppWidgetWorker",
                    ExistingPeriodicWorkPolicy.UPDATE,
                    capture(request),
                )
            }
            val spec = request.captured.workSpec
            assertEquals(UpdateAppWidgetWorker::class.java.name, spec.workerClassName)
            assertEquals(TimeUnit.HOURS.toMillis(6), spec.intervalDuration)
            assertEquals(TimeUnit.MINUTES.toMillis(15), spec.initialDelay)
            assertEquals(NetworkType.CONNECTED, spec.constraints.requiredNetworkType)
            assertEquals(BackoffPolicy.LINEAR, spec.backoffPolicy)
        }

    @Test
    fun `given a failure that can't pass on its own, when the worker runs, then it is not retried`() =
        runTest {
            // Given
            coEvery { refreshContributionsUseCase(null) } returns
                Failed(DomainError(IllegalStateException("No user in the contribution response")))
            every { parameters.runAttemptCount } returns 0

            // When
            val result = worker.doWork()

            // Then
            assertEquals(ListenableWorker.Result.success(), result)
        }

    @Test
    fun `given the job is scheduled with the same interval, when start, then it is kept`() =
        runTest {
            // Given
            val workManager: WorkManager = mockk(relaxed = true)
            val info = mockk<WorkInfo>()
            every { info.state } returns WorkInfo.State.ENQUEUED
            every { info.tags } returns setOf("interval_hours:6")
            every { workManager.getWorkInfosForUniqueWork("UpdateAppWidgetWorker") } returns futureOf(listOf(info))

            // When
            UpdateAppWidgetWorker.start(workManager, repeatInterval = 6, logger = logger)

            // Then
            verify {
                workManager.enqueueUniquePeriodicWork("UpdateAppWidgetWorker", ExistingPeriodicWorkPolicy.KEEP, any())
            }
        }

    @Test
    fun `given the job is scheduled with another interval, when start, then it is updated`() =
        runTest {
            // Given
            val workManager: WorkManager = mockk(relaxed = true)
            val info = mockk<WorkInfo>()
            every { info.state } returns WorkInfo.State.ENQUEUED
            every { info.tags } returns setOf("interval_hours:12")
            every { workManager.getWorkInfosForUniqueWork("UpdateAppWidgetWorker") } returns futureOf(listOf(info))

            // When
            UpdateAppWidgetWorker.start(workManager, repeatInterval = 6, logger = logger)

            // Then
            verify {
                workManager.enqueueUniquePeriodicWork("UpdateAppWidgetWorker", ExistingPeriodicWorkPolicy.UPDATE, any())
            }
        }

    @Test
    fun `given the schedule lookup fails, when start, then the failure is logged and the job is updated`() =
        runTest {
            // Given
            val workManager: WorkManager = mockk(relaxed = true)
            val failure = IllegalStateException("lookup failed")
            val future = SettableFuture.create<List<WorkInfo>>()
            future.setException(failure)
            every { workManager.getWorkInfosForUniqueWork("UpdateAppWidgetWorker") } returns future

            // When
            UpdateAppWidgetWorker.start(workManager, repeatInterval = 6, logger = logger)

            // Then
            // Coroutine stack-trace recovery may hand the logger a copy of the exception.
            verify { logger.error(match { it is IllegalStateException && it.message == failure.message }) }
            verify {
                workManager.enqueueUniquePeriodicWork("UpdateAppWidgetWorker", ExistingPeriodicWorkPolicy.UPDATE, any())
            }
        }

    @Test
    fun `given the schedule lookup is cancelled, when start, then the cancellation propagates and nothing is enqueued`() =
        runTest {
            // Given
            val workManager: WorkManager = mockk(relaxed = true)
            val future = SettableFuture.create<List<WorkInfo>>()
            future.cancel(true)
            every { workManager.getWorkInfosForUniqueWork("UpdateAppWidgetWorker") } returns future

            // When
            val result = runCatching { UpdateAppWidgetWorker.start(workManager, repeatInterval = 6, logger = logger) }

            // Then
            assertTrue(result.exceptionOrNull() is CancellationException)
            verify(exactly = 0) { workManager.enqueueUniquePeriodicWork(any(), any<ExistingPeriodicWorkPolicy>(), any()) }
        }

    @Test
    fun `given an http status, when isTransient, then only 429 and 5xx are transient`() {
        listOf(429, 500, 503, 599).forEach { assertTrue("$it", UpdateAppWidgetWorker.isTransient(httpException(it))) }
        listOf(400, 401, 403, 404, 428, 499).forEach {
            assertFalse("$it", UpdateAppWidgetWorker.isTransient(httpException(it)))
        }
    }

    @Test
    fun `given network trouble, when isTransient, then it is transient`() {
        assertTrue(UpdateAppWidgetWorker.isTransient(mockk<ApolloNetworkException>()))
        assertTrue(UpdateAppWidgetWorker.isTransient(IOException("offline")))
    }

    @Test
    fun `given any other exception, when isTransient, then it is not transient`() {
        assertFalse(UpdateAppWidgetWorker.isTransient(IllegalStateException("bad")))
    }

    @Test
    fun `given a 401 response, when the worker runs, then it succeeds without a retry`() =
        runTest {
            // Given
            coEvery { refreshContributionsUseCase(null) } returns Failed(DomainError(httpException(401)))
            every { parameters.runAttemptCount } returns 0

            // When
            val result = worker.doWork()

            // Then
            assertEquals(ListenableWorker.Result.success(), result)
        }

    private fun httpException(status: Int): ApolloHttpException = mockk<ApolloHttpException>().also { every { it.statusCode } returns status }

    private fun futureOf(infos: List<WorkInfo>): SettableFuture<List<WorkInfo>> = SettableFuture.create<List<WorkInfo>>().also { it.set(infos) }
}
