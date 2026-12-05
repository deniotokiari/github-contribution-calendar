package pl.deniotokiari.githubcontributioncalendar.domain.model

import org.junit.Assert.assertSame
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError

class DomainModelsTest {

    @Test
    fun `given a DataError, when fromDataError, then a Failed DomainError keeps the throwable`() {
        // Given
        val throwable = RuntimeException("boom")

        // When
        val result = fromDataError(DataError(throwable))

        // Then
        assertSame(throwable, result.value.throwable)
    }
}
