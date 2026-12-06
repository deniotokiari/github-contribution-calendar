package pl.deniotokiari.githubcontributioncalendar.domain.usecase

import app.cash.turbine.test
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Result
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.data.repository.WidgetRepository
import pl.deniotokiari.githubcontributioncalendar.data.model.BlockSize
import pl.deniotokiari.githubcontributioncalendar.data.model.Contributions
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError
import pl.deniotokiari.githubcontributioncalendar.data.model.Opacity
import pl.deniotokiari.githubcontributioncalendar.data.model.Padding
import pl.deniotokiari.githubcontributioncalendar.data.model.StoredWidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetId
import pl.deniotokiari.githubcontributioncalendar.data.repository.ContributionsRepository
import pl.deniotokiari.githubcontributioncalendar.domain.model.WidgetConfigurationWithContributions

private val octo = UserName("octo")
private val mona = UserName("mona")
private val octoColors = Contributions(listOf("#a", "#b"))
private val monaColors = Contributions(listOf("#c"))
private val config = WidgetConfiguration(Padding(1), Opacity(120), BlockSize(30))
private val failure = IllegalStateException("store corrupted")

class GetAllWidgetsConfigurationsWithContributionsUseCaseTest {

    private val store: WidgetRepository = mockk()
    private val repository: ContributionsRepository = mockk()
    private val useCase = GetAllWidgetsConfigurationsWithContributionsUseCase(store, repository)

    private val configurations =
        MutableStateFlow<Result<List<StoredWidgetConfiguration>, DataError>>(
            Success(listOf(StoredWidgetConfiguration(octo, WidgetId(12), config), StoredWidgetConfiguration(mona, WidgetId(7), config))),
        )
    private val contributions =
        MutableStateFlow<Result<List<Pair<String, Contributions>>, DataError>>(Success(listOf("octo" to octoColors)))

    init {
        every { store.allConfigurations() } returns configurations
        every { repository.allContributions() } returns contributions
    }

    @Test
    fun `given widgets and cached contributions, when invoked, then widgets are joined by user and those without contributions dropped`() =
        runTest {
            // When
            val result = useCase(Unit).first()

            // Then
            assertEquals(
                Success(listOf(WidgetConfigurationWithContributions(config, octoColors, octo, WidgetId(12)))),
                result,
            )
        }

    @Test
    fun `given a running collection, when contributions change, then a new joined list is emitted`() = runTest {
        useCase(Unit).test {
            // Given
            assertEquals(1, (awaitItem() as Success).value.size)

            // When
            contributions.value = Success(listOf("octo" to octoColors, "mona" to monaColors))

            // Then
            assertEquals(listOf(octo, mona), (awaitItem() as Success).value.map { it.userName })
        }
    }

    @Test
    fun `given the configuration store fails, when invoked, then a DomainError keeps the throwable`() = runTest {
        // Given
        configurations.value = Failed(DataError(failure))

        // When
        val result = useCase(Unit).first()

        // Then
        assertSame(failure, (result as Failed).value.throwable)
    }

    @Test
    fun `given the contribution cache fails, when invoked, then a DomainError keeps the throwable`() = runTest {
        // Given
        contributions.value = Failed(DataError(failure))

        // When
        val result = useCase(Unit).first()

        // Then
        assertSame(failure, (result as Failed).value.throwable)
    }
}

