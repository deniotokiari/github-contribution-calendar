package pl.deniotokiari.githubcontributioncalendar.testutil

import android.app.Application
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.workmanager.koin.workManagerFactory
import org.koin.core.context.startKoin
import pl.deniotokiari.githubcontributioncalendar.appModules

/** Test application: real Koin graph with fakes on top, no Firebase calls. */
class UiTestApplication : Application() {
    override fun onCreate() {
        super.onCreate()

        startKoin {
            allowOverride(true)
            androidContext(this@UiTestApplication)
            workManagerFactory()

            modules(appModules + testModule)
        }
    }
}
