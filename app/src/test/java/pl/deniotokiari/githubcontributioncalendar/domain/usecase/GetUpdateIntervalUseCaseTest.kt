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

class GetUpdateIntervalUseCaseTest {
    private val appConfigurationRepository: AppConfigurationRepository = mockk()
    private val useCase = GetUpdateIntervalUseCase(appConfigurationRepository)

    @Test
    fun `given the repository has an interval, when invoked, then it is returned`() =
        runTest {
            // Given
            every { appConfigurationRepository.getUpdateInterval() } returns Success(6L)

            // When
            val result = useCase(Unit)

            // Then
            assertEquals(Success(6L), result)
        }

    @Test
    fun `given the repository fails, when invoked, then a DomainError with the same throwable is returned`() =
        runTest {
            // Given
            val throwable = RuntimeException("no config")
            every { appConfigurationRepository.getUpdateInterval() } returns Failed(DataError(throwable))

            // When
            val result = useCase(Unit)

            // Then
            assertSame(throwable, (result as Failed).value.throwable)
        }
}
