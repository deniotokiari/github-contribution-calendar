package pl.deniotokiari.githubcontributioncalendar.testutil

import android.app.Application
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.workmanager.koin.workManagerFactory
import org.koin.core.context.startKoin
import pl.deniotokiari.githubcontributioncalendar.appModules
import pl.deniotokiari.githubcontributioncalendar.setFirebaseCollectionEnabled

/**
 * Test application: real Koin graph with fakes on top. Firebase collection is switched off
 * (local flags only, no network) so UI tests never report to the production Firebase app.
 */
class UiTestApplication : Application() {
    override fun onCreate() {
        super.onCreate()

        setFirebaseCollectionEnabled(false)

        startKoin {
            allowOverride(true)
            androidContext(this@UiTestApplication)
            workManagerFactory()

            modules(appModules + testModule)
        }
    }
}
