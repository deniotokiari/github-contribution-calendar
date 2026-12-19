package pl.deniotokiari.githubcontributioncalendar.domain.usecase

import androidx.glance.GlanceId
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetId
import pl.deniotokiari.githubcontributioncalendar.data.repository.WidgetRepository

class GetWidgetUserNameUseCaseTest {
    private val widgetRepository: WidgetRepository = mockk()
    private val useCase = GetWidgetUserNameUseCase(widgetRepository)
    private val glanceId: GlanceId = mockk()

    @Test
    fun `given a placed widget, when invoked, then its user name is returned`() =
        runTest {
            // Given
            coEvery { widgetRepository.getGlanceId(WidgetId(12)) } returns Success(glanceId)
            coEvery { widgetRepository.getUserName(glanceId) } returns Success(UserName("octo"))

            // When
            val result = useCase(WidgetId(12))

            // Then
            assertEquals(Success(UserName("octo")), result)
        }

    @Test
    fun `given the glance id is missing, when invoked, then a DomainError with the same throwable is returned`() =
        runTest {
            // Given
            val throwable = IllegalStateException("no glance id")
            coEvery { widgetRepository.getGlanceId(WidgetId(12)) } returns Failed(DataError(throwable))

            // When
            val result = useCase(WidgetId(12))

            // Then
            assertSame(throwable, (result as Failed).value.throwable)
        }

    @Test
    fun `given the user name can't be read, when invoked, then a DomainError with the same throwable is returned`() =
        runTest {
            // Given
            val throwable = IllegalStateException("none")
            coEvery { widgetRepository.getGlanceId(WidgetId(12)) } returns Success(glanceId)
            coEvery { widgetRepository.getUserName(glanceId) } returns Failed(DataError(throwable))

            // When
            val result = useCase(WidgetId(12))

            // Then
            assertSame(throwable, (result as Failed).value.throwable)
        }
}
