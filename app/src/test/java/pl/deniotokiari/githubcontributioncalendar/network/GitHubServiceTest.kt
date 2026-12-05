package pl.deniotokiari.githubcontributioncalendar.network

import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.api.ApolloRequest
import com.apollographql.apollo.api.ApolloResponse
import com.apollographql.apollo.api.Error
import com.apollographql.apollo.api.Operation
import com.apollographql.apollo.exception.ApolloNetworkException
import com.apollographql.apollo.network.NetworkTransport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.data.datasource.GitHubRemoteDataSource
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import java.time.LocalDateTime

class GitHubServiceTest {

    private val range = LocalDateTime.of(2026, 1, 1, 0, 0) to LocalDateTime.of(2026, 12, 5, 0, 0)

    @Test
    fun `network failure reaches the data source as a DataError with the real exception`() = runTest {
        val failure = ApolloNetworkException("connection reset")
        val dataSource = dataSourceRespondingWith { it.exception(failure) }

        val result = dataSource.getUserContributions(UserName("someone"), listOf(range))

        assertTrue(result is Failed<*>)
        val throwable = ((result as Failed<*>).value as DataError).throwable
        assertTrue("got $throwable", throwable === failure)
    }

    @Test
    fun `errors-only response reaches the data source as a DataError`() = runTest {
        val dataSource = dataSourceRespondingWith {
            it.errors(listOf(Error.Builder("Could not resolve to a User").build()))
        }

        val result = dataSource.getUserContributions(UserName("someone"), listOf(range))

        assertTrue(result is Failed<*>)
        val throwable = ((result as Failed<*>).value as DataError).throwable
        assertTrue("got $throwable", throwable is IllegalStateException)
        assertTrue("got $throwable", throwable.message.orEmpty().contains("Could not resolve to a User"))
    }

    private fun dataSourceRespondingWith(
        build: (ApolloResponse.Builder<Operation.Data>) -> ApolloResponse.Builder<Operation.Data>
    ): GitHubRemoteDataSource {
        val transport = object : NetworkTransport {
            @Suppress("UNCHECKED_CAST")
            override fun <D : Operation.Data> execute(request: ApolloRequest<D>): Flow<ApolloResponse<D>> {
                val builder = ApolloResponse.Builder(request.operation, request.requestUuid)
                    as ApolloResponse.Builder<Operation.Data>
                return flowOf(build(builder).build() as ApolloResponse<D>)
            }

            override fun dispose() = Unit
        }
        val client = ApolloClient.Builder().networkTransport(transport).build()
        return GitHubRemoteDataSource(GitHubService(client))
    }
}
