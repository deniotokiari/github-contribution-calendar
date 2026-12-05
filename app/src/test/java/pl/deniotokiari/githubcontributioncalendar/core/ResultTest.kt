package pl.deniotokiari.githubcontributioncalendar.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ResultTest {

    private val success: Result<Int, String> = 5.success()
    private val failed: Result<Int, String> = "error".failed()

    @Test
    fun `given a Success, when folded, then the success branch is used`() {
        // When
        val folded = success.fold(success = { "success: $it" }, failed = { "failed: $it" })

        // Then
        assertEquals("success: 5", folded)
    }

    @Test
    fun `given a Failed, when folded, then the failed branch is used`() {
        // When
        val folded = failed.fold(success = { "success: $it" }, failed = { "failed: $it" })

        // Then
        assertEquals("failed: error", folded)
    }

    @Test
    fun `given a Success, when flatMapped, then the next result is returned`() {
        // When
        val result = success.flatMap { "next failed: $it".failed() }

        // Then
        assertEquals(Failed("next failed: 5"), result)
    }

    @Test
    fun `given a Failed, when flatMapped, then next is not called and the error is kept`() {
        // When
        val result = failed.flatMap<Int, String, Int> { error("next must not be called") }

        // Then
        assertEquals(Failed("error"), result)
    }

    @Test
    fun `given a Success, when mapSuccess, then the value is transformed`() {
        // When
        val result = success.mapSuccess { it * 2 }

        // Then
        assertEquals(Success(10), result)
    }

    @Test
    fun `given a Failed, when mapSuccess, then the block is not called and the error is kept`() {
        // When
        val result = failed.mapSuccess<Int, String, Int> { error("block must not be called") }

        // Then
        assertEquals(Failed("error"), result)
    }

    @Test
    fun `given a Failed, when mapFailure, then the error is transformed`() {
        // When
        val result = failed.mapFailure { "transformed: $it" }

        // Then
        assertEquals(Failed("transformed: error"), result)
    }

    @Test
    fun `given a Success, when mapFailure, then the block is not called and the value is kept`() {
        // When
        val result = success.mapFailure<Int, String, String> { error("block must not be called") }

        // Then
        assertEquals(Success(5), result)
    }

    @Test
    fun `given a Success, when successOrNull and failedOrNull, then value and null are returned`() {
        // Then
        assertEquals(5, success.successOrNull())
        assertNull(success.failedOrNull())
    }

    @Test
    fun `given a Failed, when successOrNull and failedOrNull, then null and error are returned`() {
        // Then
        assertNull(failed.successOrNull())
        assertEquals("error", failed.failedOrNull())
    }

    @Test
    fun `given two Successes, when combined, then transform receives both values`() {
        // Given
        val other: Result<String, String> = "test".success()

        // When
        val combined = combineResult(success, other) { num, str -> "$str: $num" }

        // Then
        assertEquals(Success("test: 5"), combined)
    }

    @Test
    fun `given the first result Failed, when combined, then its error is returned`() {
        // When
        val combined = combineResult(failed, "test".success()) { num, str -> "$str: $num" }

        // Then
        assertEquals(Failed("error"), combined)
    }

    @Test
    fun `given the second result Failed, when combined, then its error is returned`() {
        // When
        val combined = combineResult(success, "error2".failed()) { num, str -> "$str: $num" }

        // Then
        assertEquals(Failed("error2"), combined)
    }

    @Test
    fun `given both results Failed, when combined, then the first error wins`() {
        // When
        val combined = combineResult(failed, "error2".failed()) { num: Int, str: String -> "$str: $num" }

        // Then
        assertEquals(Failed("error"), combined)
    }

    @Test
    fun `given a throwable, when asFailed, then the constructor wraps it in a Failed`() {
        // Given
        val throwable = RuntimeException("test error")

        // When
        val result = throwable.asFailed { it }

        // Then
        assertSame(throwable, result.value)
    }
}
