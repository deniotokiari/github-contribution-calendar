package pl.deniotokiari.githubcontributioncalendar.network

import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.api.Optional
import pl.deniotokiari.githubcontributioncalendar.service.github.QueryUserContributionQuery

class GitHubService(
    private val apolloClient: ApolloClient,
) {
    suspend fun queryUserContribution(
        username: String,
        from: String,
        to: String,
    ): List<String>? {
        val response =
            apolloClient
                .query(
                    QueryUserContributionQuery(
                        userName = username,
                        from = Optional.present(from),
                        to = Optional.present(to),
                    ),
                ).execute()

        // execute() doesn't throw. Rethrow the real cause so the data source's catchingData turns
        // it into a DataError with a useful message: the network/parse exception as is, or the
        // GraphQL errors when there is no data. Partial data with errors is still used.
        response.exception?.let { throw it }
        val data =
            response.data
                ?: error(
                    "No data in the contribution response: " +
                        (response.errors?.joinToString { it.message }?.ifEmpty { null } ?: "unknown error"),
                )

        // An unknown user comes back as data { user: null } plus an error such as
        // "Could not resolve to a User": report that error rather than a bare null.
        val user =
            data.user ?: response.errors?.takeIf { it.isNotEmpty() }?.let { errors ->
                error("No user in the contribution response: " + errors.joinToString { it.message })
            }

        return user
            ?.contributionsCollection
            ?.contributionCalendar
            ?.weeks
            ?.flatMap { it.contributionDays }
            ?.map { it.color }
    }
}
