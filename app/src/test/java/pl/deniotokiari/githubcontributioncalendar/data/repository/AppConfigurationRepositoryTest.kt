package pl.deniotokiari.githubcontributioncalendar.data.repository

import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.data.datasource.AppConfigurationRemoteDataSource
import pl.deniotokiari.githubcontributioncalendar.data.model.Year

class AppConfigurationRepositoryTest {

    private val remoteDataSource: AppConfigurationRemoteDataSource = mockk()
    private val repository = AppConfigurationRepository(remoteDataSource)

    @Test
    fun `given remote values, when read, then each is wrapped in a Success`() {
        // Given
        every { remoteDataSource.getYears() } returns 2
        every { remoteDataSource.getRepeatInterval() } returns 6L
        every { remoteDataSource.getSupportEmail() } returns "support@example.com"

        // Then
        assertEquals(Success(Year(2)), repository.getYears())
        assertEquals(Success(6L), repository.getUpdateInterval())
        assertEquals(Success("support@example.com"), repository.getSupportEmail())
    }

    @Test
    fun `given the remote config throws, when read, then each getter returns the exception as a DataError`() {
        // Given
        val failure = IllegalStateException("not initialized")
        every { remoteDataSource.getYears() } throws failure
        every { remoteDataSource.getRepeatInterval() } throws failure
        every { remoteDataSource.getSupportEmail() } throws failure

        // Then
        assertSame(failure, (repository.getYears() as Failed).value.throwable)
        assertSame(failure, (repository.getUpdateInterval() as Failed).value.throwable)
        assertSame(failure, (repository.getSupportEmail() as Failed).value.throwable)
    }
}
