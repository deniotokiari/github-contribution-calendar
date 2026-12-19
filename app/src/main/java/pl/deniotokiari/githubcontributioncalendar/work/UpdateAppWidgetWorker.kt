package pl.deniotokiari.githubcontributioncalendar.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkRequest
import androidx.work.WorkerParameters
import com.apollographql.apollo.exception.ApolloHttpException
import com.apollographql.apollo.exception.ApolloNetworkException
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.suspendCancellableCoroutine
import org.koin.core.context.GlobalContext
import pl.deniotokiari.githubcontributioncalendar.analytics.AppAnalytics
import pl.deniotokiari.githubcontributioncalendar.core.fold
import pl.deniotokiari.githubcontributioncalendar.core.misc.Logger
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.RefreshContributionsUseCase
import java.io.IOException
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.time.DurationUnit
import kotlin.time.toDuration

class UpdateAppWidgetWorker(
    context: Context,
    private val refreshContributionsUseCase: RefreshContributionsUseCase,
    private val appAnalytics: AppAnalytics,
    private val logger: Logger,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        logger.message("update all widget worker start")

        val start = System.currentTimeMillis()
        var retryable = false
        val updatedCount =
            refreshContributionsUseCase(null).fold(
                success = { it.value },
                failed = { error ->
                    logger.error(error.throwable)
                    retryable = isTransient(error.throwable)

                    0
                },
            )

        val time = (System.currentTimeMillis() - start).toDuration(DurationUnit.MILLISECONDS)

        logger.message("$updatedCount: update all widget worker end $time")

        appAnalytics.trackAllWidgetsUpdate(
            count = updatedCount,
            time = time.inWholeMilliseconds,
        )

        return if (retryable && runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.success()
    }

    companion object {
        private const val MAX_ATTEMPTS = 3
        private const val WORK_NAME = "UpdateAppWidgetWorker"
        private const val INTERVAL_TAG_PREFIX = "interval_hours:"
        private const val SERVER_ERROR = 500
        private const val TOO_MANY_REQUESTS = 429

        // Network trouble, 5xx and rate limits can pass on their own. A missing user or a malformed
        // response can't, so retrying it only repeats the requests.
        internal fun isTransient(throwable: Throwable): Boolean =
            when (throwable) {
                is ApolloNetworkException, is IOException -> true
                is ApolloHttpException ->
                    throwable.statusCode >= SERVER_ERROR ||
                        throwable.statusCode == TOO_MANY_REQUESTS
                else -> false
            }

        // Replacing the work on every widget setup would push back the next refresh of the existing
        // widgets, so it is only replaced when the interval changed.
        // Suspends instead of blocking a pool thread. Cancelling the coroutine cancels the future.
        private suspend fun <T> ListenableFuture<T>.await(): T =
            suspendCancellableCoroutine { continuation ->
                addListener(
                    {
                        try {
                            continuation.resume(get())
                        } catch (e: ExecutionException) {
                            continuation.resumeWithException(e.cause ?: e)
                        } catch (e: CancellationException) {
                            continuation.cancel(e)
                        }
                    },
                    Runnable::run,
                )
                continuation.invokeOnCancellation { cancel(false) }
            }

        // Cancellation propagates. Any other failed lookup is logged and counts as "not scheduled".
        private suspend fun isScheduledWith(
            workManager: WorkManager,
            repeatInterval: Long,
            logger: Logger?,
        ): Boolean =
            try {
                workManager
                    .getWorkInfosForUniqueWork(WORK_NAME)
                    .await()
                    .any { !it.state.isFinished && "$INTERVAL_TAG_PREFIX$repeatInterval" in it.tags }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger?.error(e)
                false
            }

        suspend fun start(
            workManager: WorkManager,
            repeatInterval: Long,
            logger: Logger? = GlobalContext.getOrNull()?.getOrNull<Logger>(),
        ) {
            val policy =
                if (isScheduledWith(workManager, repeatInterval, logger)) {
                    ExistingPeriodicWorkPolicy.KEEP
                } else {
                    ExistingPeriodicWorkPolicy.UPDATE
                }
            val request =
                PeriodicWorkRequestBuilder<UpdateAppWidgetWorker>(
                    repeatInterval = repeatInterval,
                    repeatIntervalTimeUnit = TimeUnit.HOURS,
                ).setConstraints(
                    Constraints
                        .Builder()
                        .setRequiresDeviceIdle(false)
                        .setRequiresBatteryNotLow(false)
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                ).setBackoffCriteria(
                    BackoffPolicy.LINEAR,
                    WorkRequest.MIN_BACKOFF_MILLIS,
                    TimeUnit.MILLISECONDS,
                ).setInitialDelay(15, TimeUnit.MINUTES)
                    .addTag("$INTERVAL_TAG_PREFIX$repeatInterval")
                    .build()

            workManager.enqueueUniquePeriodicWork(
                WORK_NAME,
                policy,
                request,
            )
        }
    }
}
