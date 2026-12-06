package pl.deniotokiari.githubcontributioncalendar.domain.usecase

import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError
import pl.deniotokiari.githubcontributioncalendar.data.repository.AppConfigurationRepository
import pl.deniotokiari.githubcontributioncalendar.domain.model.Email

class GetSupportEmailUseCaseTest {
    private val appConfigurationRepository: AppConfigurationRepository = mockk()
    private val useCase = GetSupportEmailUseCase(appConfigurationRepository)

    @Test
    fun `given the repository has an email, when invoked, then it is returned as Email`() =
        runTest {
            // Given
            every { appConfigurationRepository.getSupportEmail() } returns Success("support@example.com")

            // When
            val result = useCase(Unit)

            // Then
            assertEquals(Success(Email("support@example.com")), result)
        }

    @Test
    fun `given the repository fails, when invoked, then a DomainError with the same throwable is returned`() =
        runTest {
            // Given
            val throwable = RuntimeException("Network error")
            every { appConfigurationRepository.getSupportEmail() } returns Failed(DataError(throwable))

            // When
            val result = useCase(Unit)

            // Then
            assertSame(throwable, (result as Failed).value.throwable)
        }
}
