package pl.deniotokiari.githubcontributioncalendar.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test

class CatchingDataTest {
    @Test
    fun `given a block that returns, when catchingData, then Success`() {
        assertEquals(Success(3), catchingData { 3 })
    }

    @Test
    fun `given a block that throws, when catchingData, then the throwable is wrapped in a DataError`() {
        val failure = IllegalStateException("boom")

        val result = catchingData { throw failure }

        assertSame(failure, (result as Failed).value.throwable)
    }

    @Test
    fun `given a block that throws CancellationException, when catchingData, then it is rethrown`() =
        runTest {
            val cancellation = CancellationException("cancelled")

            try {
                catchingData { throw cancellation }
                fail("expected CancellationException")
            } catch (e: CancellationException) {
                assertSame(cancellation, e)
            }
        }
}
