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
import pl.deniotokiari.githubcontributioncalendar.data.model.Contributions
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError
import pl.deniotokiari.githubcontributioncalendar.data.model.Opacity
import pl.deniotokiari.githubcontributioncalendar.data.model.Padding
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetId
import pl.deniotokiari.githubcontributioncalendar.data.repository.ContributionsRepository
import pl.deniotokiari.githubcontributioncalendar.data.repository.WidgetRepository
import pl.deniotokiari.githubcontributioncalendar.domain.model.WidgetConfigurationWithContributions
import pl.deniotokiari.githubcontributioncalendar.domain.model.WidgetIdentifiers

private val octo = UserName("octo")
private val octoColors = Contributions(listOf("#a", "#b"))
private val config = WidgetConfiguration(Padding(1), Opacity(120), BlockSize(30))
private val failure = IllegalStateException("store corrupted")

class GetWidgetsConfigurationsWithContributionsUseCaseTest {
    private val store: WidgetRepository = mockk()
    private val repository: ContributionsRepository = mockk()
    private val useCase = GetWidgetsConfigurationsWithContributionsUseCase(store, repository)

    private val identifiers = WidgetIdentifiers(octo, WidgetId(12))

    @Test
    fun `given a configuration and contributions, when invoked, then they are combined for the widget`() =
        runTest {
            // Given
            every { repository.contributions(octo) } returns flowOf(Success(octoColors))
            every { store.configuration(octo, WidgetId(12)) } returns flowOf(Success(config))

            // When
            val result = useCase(identifiers).first()

            // Then
            assertEquals(Success(WidgetConfigurationWithContributions(config, octoColors, octo, WidgetId(12))), result)
        }

    @Test
    fun `given the contributions fail, when invoked, then a DomainError keeps the throwable`() =
        runTest {
            // Given
            every { repository.contributions(octo) } returns flowOf(Failed(DataError(failure)))
            every { store.configuration(octo, WidgetId(12)) } returns flowOf(Success(config))

            // When
            val result = useCase(identifiers).first()

            // Then
            assertSame(failure, (result as Failed).value.throwable)
        }

    @Test
    fun `given the configuration fails, when invoked, then a DomainError keeps the throwable`() =
        runTest {
            // Given
            every { repository.contributions(octo) } returns flowOf(Success(octoColors))
            every { store.configuration(octo, WidgetId(12)) } returns flowOf(Failed(DataError(failure)))

            // When
            val result = useCase(identifiers).first()

            // Then
            assertSame(failure, (result as Failed).value.throwable)
        }
}
