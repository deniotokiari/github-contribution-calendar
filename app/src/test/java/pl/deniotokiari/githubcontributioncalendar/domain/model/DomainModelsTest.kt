package pl.deniotokiari.githubcontributioncalendar.domain.model

import org.junit.Assert.assertSame
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError

class DomainModelsTest {

    @Test
    fun `given a DataError, when toDomain, then the DomainError keeps the throwable`() {
        // Given
        val throwable = RuntimeException("boom")

        // When
        val result = DataError(throwable).toDomain()

        // Then
        assertSame(throwable, result.throwable)
    }
}
