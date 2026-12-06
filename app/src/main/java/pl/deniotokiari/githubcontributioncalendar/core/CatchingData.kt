package pl.deniotokiari.githubcontributioncalendar.core

import kotlinx.coroutines.CancellationException
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError

/**
 * Runs [block] and wraps its outcome in a [Result]. Unlike `runCatching`, it rethrows [CancellationException],
 * so a cancelled suspend call is not turned into a [DataError]. Inline, so [block] may suspend.
 */
inline fun <T> catchingData(block: () -> T): Result<T, DataError> =
    try {
        Success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Failed(DataError(e))
    }
