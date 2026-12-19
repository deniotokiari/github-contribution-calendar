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
import pl.deniotokiari.githubcontributioncalendar.domain.model.WidgetIdentifiers
import pl.deniotokiari.githubcontributioncalendar.domain.model.WidgetRenderData

private val octo = UserName("octo")
private val octoColors = Contributions(listOf("#a", "#b"))
private val config = WidgetConfiguration(Padding(1), Opacity(120), BlockSize(30))
private val failure = IllegalStateException("store corrupted")

class GetWidgetRenderDataUseCaseTest {
    private val widgetRepository: WidgetRepository = mockk()
    private val contributionsRepository: ContributionsRepository = mockk()
    private val useCase = GetWidgetRenderDataUseCase(widgetRepository, contributionsRepository)

    private val identifiers = WidgetIdentifiers(octo, WidgetId(12))

    @Test
    fun `given a configuration and contributions, when invoked, then both are returned`() =
        runTest {
            // Given
            every { contributionsRepository.contributions(octo) } returns flowOf(Success(octoColors))
            every { widgetRepository.configuration(octo, WidgetId(12)) } returns flowOf(Success(config))

            // When
            val result = useCase(identifiers).first()

            // Then
            assertEquals(Success(WidgetRenderData(config, octoColors)), result)
        }

    @Test
    fun `given the contributions fail, when invoked, then the data has no contributions`() =
        runTest {
            // Given
            every { contributionsRepository.contributions(octo) } returns flowOf(Failed(DataError(failure)))
            every { widgetRepository.configuration(octo, WidgetId(12)) } returns flowOf(Success(config))

            // When
            val result = useCase(identifiers).first()

            // Then
            assertEquals(Success(WidgetRenderData(config, null)), result)
        }

    @Test
    fun `given the configuration fails, when invoked, then a DomainError keeps the throwable`() =
        runTest {
            // Given
            every { contributionsRepository.contributions(octo) } returns flowOf(Success(octoColors))
            every { widgetRepository.configuration(octo, WidgetId(12)) } returns flowOf(Failed(DataError(failure)))

            // When
            val result = useCase(identifiers).first()

            // Then
            assertSame(failure, (result as Failed).value.throwable)
        }
}
