@file:OptIn(ExperimentalCoroutinesApi::class)

package pl.deniotokiari.githubcontributioncalendar.ui.viewmodel

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.analytics.AppAnalytics
import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Result
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.core.misc.Logger
import pl.deniotokiari.githubcontributioncalendar.data.model.Contributions
import pl.deniotokiari.githubcontributioncalendar.data.model.StoredWidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.model.UserContributions
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetId
import pl.deniotokiari.githubcontributioncalendar.domain.model.Count
import pl.deniotokiari.githubcontributioncalendar.domain.model.DomainError
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.GetAllContributionsUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.GetAllWidgetsConfigurationsUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.ReconcileWidgetsUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.RefreshContributionsUseCase
import pl.deniotokiari.githubcontributioncalendar.testutil.MainDispatcherRule
import pl.deniotokiari.githubcontributioncalendar.ui.viewmodel.HomeViewModel.UiState

class HomeViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val getAllWidgetsConfigurationsUseCase: GetAllWidgetsConfigurationsUseCase = mockk()
    private val getAllContributionsUseCase: GetAllContributionsUseCase = mockk()
    private val refreshContributionsUseCase: RefreshContributionsUseCase = mockk()
    private val reconcileWidgetsUseCase: ReconcileWidgetsUseCase =
        mockk {
            coEvery { this@mockk(Unit) } returns Success(Count(0))
        }
    private val appAnalytics: AppAnalytics = mockk(relaxed = true)
    private val logger: Logger = mockk(relaxed = true)

    private val octo = UserName("octo")
    private val mona = UserName("mona")
    private val config = WidgetConfiguration.default()
    private val octoColors = Contributions(listOf("#a", "#b"))
    private val failure = IllegalStateException("store corrupted")

    private fun givenConfigurations(vararg items: StoredWidgetConfiguration) {
        every { getAllWidgetsConfigurationsUseCase(Unit) } returns flowOf(Success(items.toList()))
    }

    private fun givenContributions(vararg items: UserContributions) {
        every { getAllContributionsUseCase(Unit) } returns flowOf(Success(items.toList()))
    }

    private fun createViewModel() =
        HomeViewModel(
            getAllWidgetsConfigurationsUseCase,
            getAllContributionsUseCase,
            refreshContributionsUseCase,
            reconcileWidgetsUseCase,
            appAnalytics,
            logger,
            mainDispatcherRule.dispatchers,
        )

    @Test
    fun `given the home screen opens, when the ViewModel is created, then the view is tracked and state is Loading`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            givenConfigurations()
            givenContributions()

            // When
            val viewModel = createViewModel()

            // Then
            verify { appAnalytics.trackHomeView() }
            assertEquals(UiState.Loading, viewModel.uiState.value)
        }

    @Test
    fun `given widgets and their contributions, when loaded, then Content joins each widget with its user's colors`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            givenConfigurations(
                StoredWidgetConfiguration(octo, WidgetId(12), config),
                StoredWidgetConfiguration(mona, WidgetId(7), config),
            )
            givenContributions(
                UserContributions(octo, octoColors),
                UserContributions(mona, Contributions(listOf("#c"))),
            )

            // When
            val viewModel = createViewModel()
            advanceUntilIdle()

            // Then
            val content = viewModel.uiState.value as UiState.Content
            assertFalse(content.refreshing)
            assertEquals(
                setOf(
                    UiState.Widget("octo", 12, config, octoColors),
                    UiState.Widget("mona", 7, config, Contributions(listOf("#c"))),
                ),
                with(content) { items }.toSet(),
            )
        }

    @Test
    fun `given a widget whose user has no cached contributions, when items are built, then it gets an empty grid`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            givenConfigurations(
                StoredWidgetConfiguration(octo, WidgetId(12), config),
                StoredWidgetConfiguration(mona, WidgetId(7), config),
            )
            givenContributions(UserContributions(octo, octoColors))

            // When
            val viewModel = createViewModel()
            advanceUntilIdle()

            // Then
            val content = viewModel.uiState.value as UiState.Content
            assertEquals(
                Contributions(emptyList()),
                with(content) { items }.single { it.name == "mona" }.contributions,
            )
        }

    @Test
    fun `given no widgets and no cached contributions, when loaded, then state is Empty`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            givenConfigurations()
            givenContributions()

            // When
            val viewModel = createViewModel()
            advanceUntilIdle()

            // Then
            assertEquals(UiState.Empty, viewModel.uiState.value)
        }

    @Test
    fun `given no widgets but cached contributions, when loaded, then state is Empty`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            givenConfigurations()
            givenContributions(UserContributions(octo, octoColors))

            // When
            val viewModel = createViewModel()
            advanceUntilIdle()

            // Then
            assertEquals(UiState.Empty, viewModel.uiState.value)
        }

    @Test
    fun `given widgets but no cached contributions, when loaded, then Content shows them with empty grids`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            givenConfigurations(StoredWidgetConfiguration(octo, WidgetId(12), config))
            givenContributions()

            // When
            val viewModel = createViewModel()
            advanceUntilIdle()

            // Then
            val content = viewModel.uiState.value as UiState.Content
            assertEquals(
                listOf(UiState.Widget("octo", 12, config, Contributions(emptyList()))),
                with(content) { items },
            )
        }

    @Test
    fun `given widgets but the contributions stream fails, when loaded, then the error is logged and Content shows empty grids`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            givenConfigurations(StoredWidgetConfiguration(octo, WidgetId(12), config))
            every { getAllContributionsUseCase(Unit) } returns flowOf(Failed(DomainError(failure)))

            // When
            val viewModel = createViewModel()
            advanceUntilIdle()

            // Then
            verify { logger.error(failure) }
            val content = viewModel.uiState.value as UiState.Content
            assertEquals(
                listOf(UiState.Widget("octo", 12, config, Contributions(emptyList()))),
                with(content) { items },
            )
        }

    @Test
    fun `given Content, when the contributions stream later emits an empty list, then the widgets stay with empty grids`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            givenConfigurations(StoredWidgetConfiguration(octo, WidgetId(12), config))
            val contributions =
                MutableStateFlow<Result<List<UserContributions>, DomainError>>(
                    Success(listOf(UserContributions(octo, octoColors))),
                )
            every { getAllContributionsUseCase(Unit) } returns contributions
            val viewModel = createViewModel()
            advanceUntilIdle()

            // When
            contributions.value = Success(emptyList())
            advanceUntilIdle()

            // Then
            val content = viewModel.uiState.value as UiState.Content
            assertEquals(
                listOf(UiState.Widget("octo", 12, config, Contributions(emptyList()))),
                with(content) { items },
            )
        }

    @Test
    fun `given the configurations stream fails initially, when loaded, then the error is logged and state is not Empty`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            every { getAllWidgetsConfigurationsUseCase(Unit) } returns flowOf(Failed(DomainError(failure)))
            every { getAllContributionsUseCase(Unit) } returns flowOf(Failed(DomainError(failure)))

            // When
            val viewModel = createViewModel()
            advanceUntilIdle()

            // Then
            assertEquals(UiState.Loading, viewModel.uiState.value)
            verify(exactly = 2) { logger.error(failure) }
        }

    @Test
    fun `given Content, when the configurations stream later fails, then the last Content is kept`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            val configurations =
                MutableStateFlow<Result<List<StoredWidgetConfiguration>, DomainError>>(
                    Success(listOf(StoredWidgetConfiguration(octo, WidgetId(12), config))),
                )
            every { getAllWidgetsConfigurationsUseCase(Unit) } returns configurations
            givenContributions(UserContributions(octo, octoColors))
            val viewModel = createViewModel()
            advanceUntilIdle()
            val before = viewModel.uiState.value

            // When
            configurations.value = Failed(DomainError(failure))
            advanceUntilIdle()

            // Then
            assertEquals(before, viewModel.uiState.value)
            assertTrue(before is UiState.Content)
            verify { logger.error(failure) }
        }

    @Test
    fun `given Content, when refreshing, then refreshing is shown during the update and the count is tracked`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            givenConfigurations(StoredWidgetConfiguration(octo, WidgetId(12), config))
            givenContributions(UserContributions(octo, octoColors))
            val viewModel = createViewModel()
            advanceUntilIdle()
            var refreshingDuringUpdate = false
            coEvery { refreshContributionsUseCase(null) } coAnswers {
                refreshingDuringUpdate = (viewModel.uiState.value as UiState.Content).refreshing
                Success(Count(3))
            }

            // When
            viewModel.refreshUsersContributions()
            advanceUntilIdle()

            // Then
            assertTrue(refreshingDuringUpdate)
            assertFalse((viewModel.uiState.value as UiState.Content).refreshing)
            verify { appAnalytics.trackHomeRefresh(3) }
        }

    @Test
    fun `given a refresh is running, when refreshing again, then only one run starts`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            givenConfigurations(StoredWidgetConfiguration(octo, WidgetId(12), config))
            givenContributions(UserContributions(octo, octoColors))
            coEvery { refreshContributionsUseCase(null) } coAnswers {
                kotlinx.coroutines.delay(1_000)
                Success(Count(1))
            }
            val viewModel = createViewModel()
            advanceUntilIdle()

            // When
            viewModel.refreshUsersContributions()
            viewModel.refreshUsersContributions()
            advanceUntilIdle()

            // Then
            coVerify(exactly = 1) { refreshContributionsUseCase(null) }
            verify(exactly = 1) { appAnalytics.trackHomeRefresh(any()) }
        }

    @Test
    fun `given the update fails, when refreshing, then zero is tracked and refreshing ends`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            givenConfigurations(StoredWidgetConfiguration(octo, WidgetId(12), config))
            givenContributions(UserContributions(octo, octoColors))
            coEvery { refreshContributionsUseCase(null) } returns Failed(DomainError(failure))
            val viewModel = createViewModel()
            advanceUntilIdle()

            // When
            viewModel.refreshUsersContributions()
            advanceUntilIdle()

            // Then
            verify { appAnalytics.trackHomeRefresh(0) }
            assertFalse((viewModel.uiState.value as UiState.Content).refreshing)
        }

    @Test
    fun `given Empty, when refreshing, then state stays Empty`() =
        runTest(mainDispatcherRule.dispatcher) {
            // Given
            givenConfigurations()
            givenContributions()
            coEvery { refreshContributionsUseCase(null) } returns Success(Count(0))
            val viewModel = createViewModel()
            advanceUntilIdle()

            // When
            viewModel.refreshUsersContributions()
            advanceUntilIdle()

            // Then
            assertEquals(UiState.Empty, viewModel.uiState.value)
        }
}
