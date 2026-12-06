@file:OptIn(ExperimentalCoroutinesApi::class)

package pl.deniotokiari.githubcontributioncalendar.ui.viewmodel

import kotlinx.coroutines.ExperimentalCoroutinesApi
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.analytics.AppAnalytics
import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.domain.model.DomainError
import pl.deniotokiari.githubcontributioncalendar.domain.model.Email
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.GetSupportEmailUseCase
import pl.deniotokiari.githubcontributioncalendar.testutil.MainDispatcherRule

class AboutViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val appAnalytics: AppAnalytics = mockk(relaxed = true)
    private val getSupportEmailUseCase: GetSupportEmailUseCase = mockk()

    @Test
    fun `given a support email, when the about screen opens, then the view is tracked and the email shown`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            coEvery { getSupportEmailUseCase(Unit) } returns Success(Email("support@example.com"))

            // When
            val viewModel = AboutViewModel(appAnalytics, getSupportEmailUseCase)
            advanceUntilIdle()

            // Then
            verify { appAnalytics.trackAboutView() }
            assertEquals(AboutViewModel.UiState.Idle("support@example.com"), viewModel.uiState.value)
        }

    @Test
    fun `given the email can't be read, when the about screen opens, then it stays Loading`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            coEvery { getSupportEmailUseCase(Unit) } returns Failed(DomainError(IllegalStateException("no config")))

            // When
            val viewModel = AboutViewModel(appAnalytics, getSupportEmailUseCase)
            advanceUntilIdle()

            // Then
            assertEquals(AboutViewModel.UiState.Loading, viewModel.uiState.value)
        }

    @Test
    fun `given a blank support email, when the about screen opens, then it stays Loading`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            coEvery { getSupportEmailUseCase(Unit) } returns Success(Email("  "))

            // When
            val viewModel = AboutViewModel(appAnalytics, getSupportEmailUseCase)
            advanceUntilIdle()

            // Then
            assertEquals(AboutViewModel.UiState.Loading, viewModel.uiState.value)
        }

    @Test
    fun `given the about screen, when the email link is clicked or fails to open, then each is tracked`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            coEvery { getSupportEmailUseCase(Unit) } returns Success(Email("support@example.com"))
            val viewModel = AboutViewModel(appAnalytics, getSupportEmailUseCase)

            // When
            viewModel.onSupportEmailClicked()
            viewModel.onSupportEmailClickFailed()

            // Then
            verify { appAnalytics.trackOpenSupportEmail() }
            verify { appAnalytics.trackOpenSupportEmailFailed() }
        }
}
