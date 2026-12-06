package pl.deniotokiari.githubcontributioncalendar.domain.usecase

import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.data.model.BlockSize
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError
import pl.deniotokiari.githubcontributioncalendar.data.model.Opacity
import pl.deniotokiari.githubcontributioncalendar.data.model.Padding
import pl.deniotokiari.githubcontributioncalendar.data.model.StoredWidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetId
import pl.deniotokiari.githubcontributioncalendar.data.repository.WidgetRepository

private val octo = UserName("octo")
private val config = WidgetConfiguration(Padding(1), Opacity(120), BlockSize(30))
private val failure = IllegalStateException("store corrupted")

class GetAllWidgetsConfigurationsUseCaseTest {
    private val store: WidgetRepository = mockk()
    private val useCase = GetAllWidgetsConfigurationsUseCase(store)

    @Test
    fun `given stored configurations, when invoked, then each is returned as a named configuration`() =
        runTest {
            // Given
            every { store.allConfigurations() } returns
                flowOf(Success(listOf(StoredWidgetConfiguration(octo, WidgetId(12), config))))

            // When
            val result = useCase(Unit).first()

            // Then
            assertEquals(Success(listOf(StoredWidgetConfiguration(octo, WidgetId(12), config))), result)
        }

    @Test
    fun `given the store fails, when invoked, then a DomainError keeps the throwable`() =
        runTest {
            // Given
            every { store.allConfigurations() } returns flowOf(Failed(DataError(failure)))

            // When
            val result = useCase(Unit).first()

            // Then
            assertSame(failure, (result as Failed).value.throwable)
        }
}
