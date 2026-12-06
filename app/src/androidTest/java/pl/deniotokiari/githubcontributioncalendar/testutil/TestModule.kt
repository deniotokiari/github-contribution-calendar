package pl.deniotokiari.githubcontributioncalendar.testutil

import org.koin.dsl.bind
import org.koin.dsl.module
import pl.deniotokiari.githubcontributioncalendar.analytics.Analytics
import pl.deniotokiari.githubcontributioncalendar.data.datasource.AppConfigurationRemoteDataSource
import pl.deniotokiari.githubcontributioncalendar.data.datasource.GitHubRemoteDataSource
import pl.deniotokiari.githubcontributioncalendar.data.datasource.GlanceIdProvider

val testModule =
    module {
        single<AppConfigurationRemoteDataSource> { FakeAppConfigurationRemoteDataSource() }
        factory<GitHubRemoteDataSource> { FakeGitHubRemoteDataSource() }
        single { FakeGlanceIdProvider() } bind GlanceIdProvider::class
        single<Analytics> { NoOpAnalytics }
    }
