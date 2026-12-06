package pl.deniotokiari.githubcontributioncalendar

import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import pl.deniotokiari.githubcontributioncalendar.data.dataModule
import pl.deniotokiari.githubcontributioncalendar.data.datasource.ApolloGitHubRemoteDataSource
import pl.deniotokiari.githubcontributioncalendar.data.datasource.AppConfigurationRemoteDataSource
import pl.deniotokiari.githubcontributioncalendar.data.datasource.FirebaseAppConfigurationRemoteDataSource
import pl.deniotokiari.githubcontributioncalendar.data.datasource.GitHubRemoteDataSource
import pl.deniotokiari.githubcontributioncalendar.domain.domainModule
import pl.deniotokiari.githubcontributioncalendar.network.GitHubService
import pl.deniotokiari.githubcontributioncalendar.ui.uiModule
import pl.deniotokiari.githubcontributioncalendar.work.workModule

class AppModulesTest {
    @Test
    fun `appModules holds every production module`() {
        assertEquals(listOf(appModule, dataModule, domainModule, workModule, uiModule), appModules)
    }

    @Test
    fun `dataModule binds the remote data sources to their interfaces`() {
        // Koin's verify() can't build the Android/Firebase types on the JVM, so resolve the bindings for real.
        val externals =
            module {
                single { mockk<GitHubService>() }
                single { mockk<FirebaseRemoteConfig>(relaxed = true) }
            }
        val koin = koinApplication { modules(dataModule, externals) }.koin

        assertTrue(koin.get<GitHubRemoteDataSource>() is ApolloGitHubRemoteDataSource)
        assertTrue(koin.get<AppConfigurationRemoteDataSource>() is FirebaseAppConfigurationRemoteDataSource)
    }
}
