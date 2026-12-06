package pl.deniotokiari.githubcontributioncalendar.testutil

import pl.deniotokiari.githubcontributioncalendar.data.datasource.AppConfigurationRemoteDataSource

class FakeAppConfigurationRemoteDataSource : AppConfigurationRemoteDataSource {
    override suspend fun awaitActivation(timeoutMs: Long) = Unit

    override fun getRepeatInterval(): Long = 6L

    override fun getSupportEmail(): String = Fixtures.SUPPORT_EMAIL

    override fun getGitHubToken(): String = ""

    override fun getGitHubUrl(): String = "http://127.0.0.1:9/graphql"

    override fun getYears(): Int = 1
}
