package pl.deniotokiari.githubcontributioncalendar.data

import org.koin.core.module.dsl.factoryOf
import org.koin.core.qualifier.named
import org.koin.dsl.bind
import org.koin.dsl.module
import pl.deniotokiari.githubcontributioncalendar.CONTRIBUTION_STORE
import pl.deniotokiari.githubcontributioncalendar.WIDGET_CONFIGURATION_STORE
import pl.deniotokiari.githubcontributioncalendar.data.datasource.AndroidBitmapDataSource
import pl.deniotokiari.githubcontributioncalendar.data.datasource.ApolloGitHubRemoteDataSource
import pl.deniotokiari.githubcontributioncalendar.data.datasource.AppConfigurationRemoteDataSource
import pl.deniotokiari.githubcontributioncalendar.data.datasource.AppWidgetGlanceIdProvider
import pl.deniotokiari.githubcontributioncalendar.data.datasource.BitmapDataSource
import pl.deniotokiari.githubcontributioncalendar.data.datasource.FirebaseAppConfigurationRemoteDataSource
import pl.deniotokiari.githubcontributioncalendar.data.datasource.GitHubLocalDataSource
import pl.deniotokiari.githubcontributioncalendar.data.datasource.GitHubRemoteDataSource
import pl.deniotokiari.githubcontributioncalendar.data.datasource.GlanceIdProvider
import pl.deniotokiari.githubcontributioncalendar.data.datasource.WidgetConfigurationDataStore
import pl.deniotokiari.githubcontributioncalendar.data.datasource.WidgetDataSource
import pl.deniotokiari.githubcontributioncalendar.data.repository.AndroidBitmapRepository
import pl.deniotokiari.githubcontributioncalendar.data.repository.AppConfigurationRepository
import pl.deniotokiari.githubcontributioncalendar.data.repository.BitmapRepository
import pl.deniotokiari.githubcontributioncalendar.data.repository.ContributionsRepository
import pl.deniotokiari.githubcontributioncalendar.data.repository.WidgetRepository

val dataModule =
    module {
        // dataSource
        single<AppConfigurationRemoteDataSource> {
            FirebaseAppConfigurationRemoteDataSource(get())
        }
        factoryOf(::AndroidBitmapDataSource) bind BitmapDataSource::class
        factoryOf(::ApolloGitHubRemoteDataSource) bind GitHubRemoteDataSource::class
        factory { GitHubLocalDataSource(get(named(CONTRIBUTION_STORE)), get()) }
        factory { WidgetConfigurationDataStore(get(named(WIDGET_CONFIGURATION_STORE)), get()) }
        factoryOf(::AppWidgetGlanceIdProvider) bind GlanceIdProvider::class
        factoryOf(::WidgetDataSource)

        // repository
        factoryOf(::AppConfigurationRepository)
        factoryOf(::AndroidBitmapRepository) bind BitmapRepository::class
        factoryOf(::ContributionsRepository)
        factoryOf(::WidgetRepository)
    }
