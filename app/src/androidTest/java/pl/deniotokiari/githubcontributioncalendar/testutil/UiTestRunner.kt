package pl.deniotokiari.githubcontributioncalendar.testutil

import android.app.Application
import android.content.Context
import androidx.test.runner.AndroidJUnitRunner

class UiTestRunner : AndroidJUnitRunner() {
    override fun newApplication(
        cl: ClassLoader?,
        className: String?,
        context: Context?,
    ): Application = super.newApplication(cl, UiTestApplication::class.java.name, context)
}
