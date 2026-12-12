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
import pl.deniotokiari.githubcontributioncalendar.data.model.Contributions
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError
import pl.deniotokiari.githubcontributioncalendar.data.model.UserContributions
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.repository.ContributionsRepository

private val octo = UserName("octo")
private val mona = UserName("mona")
private val octoColors = Contributions(listOf("#a", "#b"))
private val monaColors = Contributions(listOf("#c"))
private val failure = IllegalStateException("store corrupted")

class GetAllContributionsUseCaseTest {
    private val repository: ContributionsRepository = mockk()
    private val useCase = GetAllContributionsUseCase(repository)

    @Test
    fun `given cached contributions, when invoked, then user names are wrapped as UserName`() =
        runTest {
            // Given
            every { repository.allContributions() } returns
                flowOf(Success(listOf(UserContributions(octo, octoColors), UserContributions(mona, monaColors))))

            // When
            val result = useCase(Unit).first()

            // Then
            assertEquals(Success(listOf(UserContributions(octo, octoColors), UserContributions(mona, monaColors))), result)
        }

    @Test
    fun `given the cache fails, when invoked, then a DomainError keeps the throwable`() =
        runTest {
            // Given
            every { repository.allContributions() } returns flowOf(Failed(DataError(failure)))

            // When
            val result = useCase(Unit).first()

            // Then
            assertSame(failure, (result as Failed).value.throwable)
        }
}
