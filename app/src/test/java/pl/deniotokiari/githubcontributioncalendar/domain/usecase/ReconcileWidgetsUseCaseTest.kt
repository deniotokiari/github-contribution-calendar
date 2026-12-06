package pl.deniotokiari.githubcontributioncalendar.domain.usecase

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError
import pl.deniotokiari.githubcontributioncalendar.data.model.StoredWidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetId
import pl.deniotokiari.githubcontributioncalendar.data.repository.ContributionsRepository
import pl.deniotokiari.githubcontributioncalendar.data.repository.WidgetRepository
import pl.deniotokiari.githubcontributioncalendar.domain.model.Count

class ReconcileWidgetsUseCaseTest {
    private val store: WidgetRepository = mockk()
    private val contributionsRepository: ContributionsRepository = mockk()
    private val useCase = ReconcileWidgetsUseCase(store, contributionsRepository)

    private val octo = UserName("octo")
    private val mona = UserName("mona")
    private val config = WidgetConfiguration.default()
    private val failure = IllegalStateException("failed")

    init {
        coEvery { store.removeConfiguration(any(), any()) } returns Success(Unit)
        coEvery { contributionsRepository.removeContributions(any()) } returns Success(Unit)
    }

    private fun givenLiveWidgets(vararg ids: Int) {
        coEvery { store.getAllAppWidgetIds() } returns Success(ids.map { WidgetId(it) })
    }

    private fun givenConfigurations(vararg items: Pair<UserName, Int>) {
        every { store.allConfigurations() } returns
            flowOf(Success(items.map { (user, id) -> StoredWidgetConfiguration(user, WidgetId(id), config) }))
    }

    @Test
    fun `given an orphan configuration, when invoked, then it and its user's contributions are removed`() =
        runTest {
            givenLiveWidgets(1)
            givenConfigurations(octo to 1, mona to 2)

            val result = useCase(Unit)

            assertEquals(Success(Count(1)), result)
            coVerify { store.removeConfiguration(mona, WidgetId(2)) }
            coVerify { contributionsRepository.removeContributions(mona) }
            coVerify(exactly = 0) { store.removeConfiguration(octo, any()) }
            coVerify(exactly = 0) { contributionsRepository.removeContributions(octo) }
        }

    @Test
    fun `given only live widgets, when invoked, then nothing is removed`() =
        runTest {
            givenLiveWidgets(1, 2)
            givenConfigurations(octo to 1, mona to 2)

            val result = useCase(Unit)

            assertEquals(Success(Count(0)), result)
            coVerify(exactly = 0) { store.removeConfiguration(any(), any()) }
            coVerify(exactly = 0) { contributionsRepository.removeContributions(any()) }
        }

    @Test
    fun `given an orphan and a live widget of the same user, when invoked, then contributions are kept`() =
        runTest {
            givenLiveWidgets(1)
            givenConfigurations(octo to 1, octo to 2)

            val result = useCase(Unit)

            assertEquals(Success(Count(1)), result)
            coVerify { store.removeConfiguration(octo, WidgetId(2)) }
            coVerify(exactly = 0) { contributionsRepository.removeContributions(any()) }
        }

    @Test
    fun `given all of a user's widgets are orphans, when invoked, then contributions are removed once`() =
        runTest {
            givenLiveWidgets()
            givenConfigurations(octo to 1, octo to 2)

            val result = useCase(Unit)

            assertEquals(Success(Count(2)), result)
            coVerify(exactly = 1) { contributionsRepository.removeContributions(octo) }
        }

    @Test
    fun `given the live widgets can't be read, when invoked, then nothing is removed and the error is returned`() =
        runTest {
            coEvery { store.getAllAppWidgetIds() } returns Failed(DataError(failure))
            givenConfigurations(octo to 1)

            val result = useCase(Unit)

            assertSame(failure, (result as Failed).value.throwable)
            coVerify(exactly = 0) { store.removeConfiguration(any(), any()) }
        }

    @Test
    fun `given the configurations can't be read, when invoked, then the error is returned`() =
        runTest {
            givenLiveWidgets(1)
            every { store.allConfigurations() } returns flowOf(Failed(DataError(failure)))

            val result = useCase(Unit)

            assertSame(failure, (result as Failed).value.throwable)
            coVerify(exactly = 0) { contributionsRepository.removeContributions(any()) }
        }
}
