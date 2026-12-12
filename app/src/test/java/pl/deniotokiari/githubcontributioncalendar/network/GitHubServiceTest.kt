package pl.deniotokiari.githubcontributioncalendar.network

import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.api.ApolloRequest
import com.apollographql.apollo.api.ApolloResponse
import com.apollographql.apollo.api.Error
import com.apollographql.apollo.api.Operation
import com.apollographql.apollo.exception.ApolloNetworkException
import com.apollographql.apollo.network.NetworkTransport
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.data.datasource.ApolloGitHubRemoteDataSource
import pl.deniotokiari.githubcontributioncalendar.data.datasource.AppConfigurationRemoteDataSource
import pl.deniotokiari.githubcontributioncalendar.data.datasource.GitHubRemoteDataSource
import pl.deniotokiari.githubcontributioncalendar.data.model.Contributions
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError
import pl.deniotokiari.githubcontributioncalendar.data.model.DateRange
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.service.github.QueryUserContributionQuery
import java.time.LocalDateTime

class GitHubServiceTest {
    private val range = DateRange(LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 12, 5, 0, 0))

    @Test
    fun `given a calendar with several weeks, when queried, then days are flattened into one color list`() =
        runTest {
            // Given
            val dataSource = dataSourceRespondingWith { it.data(data(listOf("#a1", "#a2"), listOf("#b1"))) }

            // When
            val result = dataSource.getUserContributions(UserName("someone"), listOf(range))

            // Then
            assertEquals(Success(Contributions(listOf("#a1", "#a2", "#b1"))), result)
        }

    @Test
    fun `given partial data with errors, when queried, then the data is still used`() =
        runTest {
            // Given
            val dataSource =
                dataSourceRespondingWith {
                    it
                        .data(data(listOf("#a1")))
                        .errors(listOf(Error.Builder("Something was partially unavailable").build()))
                }

            // When
            val result = dataSource.getUserContributions(UserName("someone"), listOf(range))

            // Then
            assertEquals(Success(Contributions(listOf("#a1"))), result)
        }

    @Test
    fun `given a network failure, when queried, then a DataError carries the real exception`() =
        runTest {
            val failure = ApolloNetworkException("connection reset")
            val dataSource = dataSourceRespondingWith { it.exception(failure) }

            // When
            val result = dataSource.getUserContributions(UserName("someone"), listOf(range))

            // Then
            assertTrue(result is Failed<*>)
            val throwable = ((result as Failed<*>).value as DataError).throwable
            assertTrue("got $throwable", throwable === failure)
        }

    @Test
    fun `given an errors-only response, when queried, then a DataError carries the GraphQL error`() =
        runTest {
            // Given
            val dataSource =
                dataSourceRespondingWith {
                    it.errors(listOf(Error.Builder("Could not resolve to a User").build()))
                }

            // When
            val result = dataSource.getUserContributions(UserName("someone"), listOf(range))

            // Then
            assertTrue(result is Failed<*>)
            val throwable = ((result as Failed<*>).value as DataError).throwable
            assertTrue("got $throwable", throwable is IllegalStateException)
            assertTrue("got $throwable", throwable.message.orEmpty().contains("Could not resolve to a User"))
        }

    @Test
    fun `given an unknown user, when queried, then a DataError carries the GraphQL error`() =
        runTest {
            // Given
            val dataSource =
                dataSourceRespondingWith {
                    it
                        .data(QueryUserContributionQuery.Data(user = null))
                        .errors(
                            listOf(Error.Builder("Could not resolve to a User with the login of 'someone'.").build()),
                        )
                }

            // When
            val result = dataSource.getUserContributions(UserName("someone"), listOf(range))

            // Then
            assertTrue(result is Failed<*>)
            val throwable = ((result as Failed<*>).value as DataError).throwable
            assertTrue("got $throwable", throwable.message.orEmpty().contains("Could not resolve to a User"))
        }

    private fun data(vararg weeks: List<String>) =
        QueryUserContributionQuery.Data(
            user =
                QueryUserContributionQuery.User(
                    contributionsCollection =
                        QueryUserContributionQuery.ContributionsCollection(
                            contributionCalendar =
                                QueryUserContributionQuery.ContributionCalendar(
                                    weeks =
                                        weeks.map { colors ->
                                            QueryUserContributionQuery.Week(
                                                contributionDays =
                                                    colors.map {
                                                        QueryUserContributionQuery
                                                            .ContributionDay(
                                                                color = it,
                                                            )
                                                    },
                                            )
                                        },
                                ),
                        ),
                ),
        )

    private fun dataSourceRespondingWith(
        build: (ApolloResponse.Builder<Operation.Data>) -> ApolloResponse.Builder<Operation.Data>,
    ): GitHubRemoteDataSource {
        val transport =
            object : NetworkTransport {
                @Suppress("UNCHECKED_CAST")
                override fun <D : Operation.Data> execute(request: ApolloRequest<D>): Flow<ApolloResponse<D>> {
                    val builder =
                        ApolloResponse.Builder(request.operation, request.requestUuid)
                            as ApolloResponse.Builder<Operation.Data>
                    return flowOf(build(builder).build() as ApolloResponse<D>)
                }

                override fun dispose() = Unit
            }
        val client = ApolloClient.Builder().networkTransport(transport).build()
        val appConfiguration =
            mockk<AppConfigurationRemoteDataSource> {
                coEvery { awaitActivation(any()) } returns Unit
                every { getGitHubToken() } returns "token"
            }
        return ApolloGitHubRemoteDataSource(GitHubService(client), appConfiguration)
    }
}
