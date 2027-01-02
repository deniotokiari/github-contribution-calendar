package pl.deniotokiari.githubcontributioncalendar.domain.usecase

import androidx.glance.GlanceId
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetId
import pl.deniotokiari.githubcontributioncalendar.data.repository.WidgetRepository

class GetAppWidgetIdUseCaseTest {
    private val widgetRepository: WidgetRepository = mockk()
    private val useCase = GetAppWidgetIdUseCase(widgetRepository)
    private val glanceId: GlanceId = mockk()

    @Test
    fun `given a placed widget, when invoked, then its app widget id is returned`() {
        // Given
        every { widgetRepository.getAppWidgetId(glanceId) } returns Success(WidgetId(12))

        // When
        val result = useCase(glanceId)

        // Then
        assertEquals(Success(WidgetId(12)), result)
    }

    @Test
    fun `given the id can't be read, when invoked, then a DomainError with the same throwable is returned`() {
        // Given
        val throwable = IllegalStateException("no id")
        every { widgetRepository.getAppWidgetId(glanceId) } returns Failed(DataError(throwable))

        // When
        val result = useCase(glanceId)

        // Then
        assertSame(throwable, (result as Failed).value.throwable)
    }
}
