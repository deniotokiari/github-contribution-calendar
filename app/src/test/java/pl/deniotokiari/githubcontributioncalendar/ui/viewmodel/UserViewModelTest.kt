@file:OptIn(ExperimentalCoroutinesApi::class)

package pl.deniotokiari.githubcontributioncalendar.ui.viewmodel

import androidx.lifecycle.ViewModelStore
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.analytics.AppAnalytics
import pl.deniotokiari.githubcontributioncalendar.core.ApplicationScope
import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.core.misc.Logger
import pl.deniotokiari.githubcontributioncalendar.data.model.BlockSize
import pl.deniotokiari.githubcontributioncalendar.data.model.Contributions
import pl.deniotokiari.githubcontributioncalendar.data.model.Opacity
import pl.deniotokiari.githubcontributioncalendar.data.model.Padding
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetId
import pl.deniotokiari.githubcontributioncalendar.domain.model.Count
import pl.deniotokiari.githubcontributioncalendar.domain.model.DomainError
import pl.deniotokiari.githubcontributioncalendar.domain.model.WidgetConfigurationWithContributions
import pl.deniotokiari.githubcontributioncalendar.domain.model.WidgetIdentifiers
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.GetWidgetsConfigurationsWithContributionsUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.RefreshContributionsUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.UpdateWidgetConfigurationUseCase
import pl.deniotokiari.githubcontributioncalendar.testutil.MainDispatcherRule

class UserViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val appAnalytics: AppAnalytics = mockk(relaxed = true)
    private val updateWidgetConfigurationUseCase: UpdateWidgetConfigurationUseCase = mockk()
    private val refreshContributionsUseCase: RefreshContributionsUseCase = mockk()
    private val getWidgetsConfigurationsWithContributionsUseCase: GetWidgetsConfigurationsWithContributionsUseCase =
        mockk()
    private val logger: Logger = mockk(relaxed = true)

    private val octo = UserName("octo")
    private val identifiers = WidgetIdentifiers(octo, WidgetId(12))
    private val storedConfig = WidgetConfiguration(Padding(1), Opacity(120), BlockSize(30))
    private val colors = Contributions(listOf("#a", "#b"))
    private val failure = IllegalStateException("store corrupted")

    init {
        every { getWidgetsConfigurationsWithContributionsUseCase(identifiers) } returns
            flowOf(
                Success(WidgetConfigurationWithContributions(storedConfig, colors, octo, WidgetId(12))),
            )
        coEvery { updateWidgetConfigurationUseCase(any()) } returns Success(Unit)
    }

    private fun createViewModel() =
        UserViewModel(
            user = "octo",
            widgetId = 12,
            appAnalytics = appAnalytics,
            updateWidgetConfigurationUseCase = updateWidgetConfigurationUseCase,
            refreshContributionsUseCase = refreshContributionsUseCase,
            getWidgetsConfigurationsWithContributionsUseCase = getWidgetsConfigurationsWithContributionsUseCase,
            logger = logger,
            dispatchers = mainDispatcherRule.dispatchers,
            applicationScope = ApplicationScope(TestScope(mainDispatcherRule.dispatcher)),
        )

    @Test
    fun `given the user screen opens, when the ViewModel is created, then the view is tracked and defaults are shown`() =
        runTest(mainDispatcherRule.dispatcher) {
            // When
            val viewModel = createViewModel()

            // Then
            verify { appAnalytics.trackUserView("octo") }
            assertEquals(UserViewModel.UiState.default("octo"), viewModel.uiState.value)
        }

    @Test
    fun `given a stored widget, when loaded, then its contributions and configuration are shown`() =
        runTest(mainDispatcherRule.dispatcher) {
            // When
            val viewModel = createViewModel()
            advanceUntilIdle()

            // Then
            assertEquals(colors, viewModel.uiState.value.contributions)
            assertEquals(storedConfig, viewModel.uiState.value.config)
        }

    @Test
    fun `given the widget stream fails, when loaded, then the error is logged and defaults stay`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            every { getWidgetsConfigurationsWithContributionsUseCase(identifiers) } returns
                flowOf(Failed(DomainError(failure)))

            // When
            val viewModel = createViewModel()
            advanceUntilIdle()

            // Then
            verify { logger.error(failure) }
            assertEquals(UserViewModel.UiState.default("octo"), viewModel.uiState.value)
        }

    @Test
    fun `given a loaded widget, when refreshing, then refreshing is shown during the update and the refresh is tracked`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            val viewModel = createViewModel()
            advanceUntilIdle()
            var refreshingDuringUpdate = false
            coEvery { refreshContributionsUseCase(setOf(octo)) } coAnswers {
                refreshingDuringUpdate = viewModel.uiState.value.refreshing
                Success(Count(1))
            }

            // When
            viewModel.refreshUserContribution()
            advanceUntilIdle()

            // Then
            assertTrue(refreshingDuringUpdate)
            assertFalse(viewModel.uiState.value.refreshing)
            verify { appAnalytics.trackUserRefresh("octo") }
        }

    @Test
    fun `given the refresh fails, when refreshing, then the error is logged and refreshing ends`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            coEvery { refreshContributionsUseCase(setOf(octo)) } returns Failed(DomainError(failure))
            val viewModel = createViewModel()
            advanceUntilIdle()

            // When
            viewModel.refreshUserContribution()
            advanceUntilIdle()

            // Then
            verify { logger.error(failure) }
            assertFalse(viewModel.uiState.value.refreshing)
        }

    @Test
    fun `given a loaded widget, when a slider changes, then the state updates at once and the widget after 300 ms`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            val viewModel = createViewModel()
            advanceUntilIdle()
            val expected = storedConfig.copy(opacity = Opacity(200))

            // When
            viewModel.updateOpacity(200)
            advanceTimeBy(299)
            runCurrent()

            // Then
            assertEquals(expected, viewModel.uiState.value.config)
            coVerify(exactly = 0) { updateWidgetConfigurationUseCase(any()) }

            // When
            advanceTimeBy(2)
            runCurrent()

            // Then
            coVerify(exactly = 1) {
                updateWidgetConfigurationUseCase(UpdateWidgetConfigurationUseCase.Params(identifiers, expected))
            }
            verify { appAnalytics.trackWidgetConfigUpdate("octo", expected) }
        }

    @Test
    fun `given several slider changes within 300 ms, when the delay passes, then only the combined last config is saved`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            val viewModel = createViewModel()
            advanceUntilIdle()

            // When
            viewModel.updateOpacity(200)
            advanceTimeBy(100)
            viewModel.updatePadding(3)
            advanceTimeBy(100)
            viewModel.updateBlockSize(50)
            advanceUntilIdle()

            // Then
            val expected = WidgetConfiguration(Padding(3), Opacity(200), BlockSize(50))
            coVerify(exactly = 1) { updateWidgetConfigurationUseCase(any()) }
            coVerify {
                updateWidgetConfigurationUseCase(
                    UpdateWidgetConfigurationUseCase.Params(identifiers, expected),
                )
            }
            verify(exactly = 1) { appAnalytics.trackWidgetConfigUpdate(any(), any()) }
        }

    @Test
    fun `given the save fails, when a slider changes, then the error is logged and the change still tracked`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            coEvery { updateWidgetConfigurationUseCase(any()) } returns Failed(DomainError(failure))
            val viewModel = createViewModel()
            advanceUntilIdle()

            // When
            viewModel.updateBlockSize(50)
            advanceUntilIdle()

            // Then
            verify { logger.error(failure) }
            verify { appAnalytics.trackWidgetConfigUpdate("octo", storedConfig.copy(blockSize = BlockSize(50))) }
        }

    @Test
    fun `given a slider change under 300 ms ago, when the ViewModel is cleared, then the config is still saved`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            val viewModel = createViewModel()
            advanceUntilIdle()
            val store = ViewModelStore()
            store.put("user", viewModel)
            val expected = storedConfig.copy(opacity = Opacity(200))

            // When
            viewModel.updateOpacity(200)
            advanceTimeBy(100)
            store.clear()
            advanceUntilIdle()

            // Then
            coVerify(exactly = 1) {
                updateWidgetConfigurationUseCase(UpdateWidgetConfigurationUseCase.Params(identifiers, expected))
            }
        }
}
