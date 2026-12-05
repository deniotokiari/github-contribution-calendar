package pl.deniotokiari.githubcontributioncalendar.data.datasource

import com.google.firebase.remoteconfig.BuildConfig
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.FirebaseRemoteConfigSettings

class AppConfigurationRemoteDataSource(
    private val remoteConfig: FirebaseRemoteConfig
) {
    init {
        remoteConfig.setConfigSettingsAsync(
            FirebaseRemoteConfigSettings
                .Builder()
                .setFetchTimeoutInSeconds(
                    if (BuildConfig.DEBUG) {
                        0
                    } else {
                        3600
                    }
                )
                .build()
        )

        // Used until the first fetch lands, so a widget added right after install still gets data.
        remoteConfig.setDefaultsAsync(DEFAULTS)

        remoteConfig.fetchAndActivate()
    }

    private companion object {
        val DEFAULTS: Map<String, Any> = mapOf(
            "years" to 1L,
            "repeat_interval" to 6L,
        )
    }

    fun getRepeatInterval(): Long = remoteConfig.getLong("repeat_interval")

    fun getSupportEmail(): String = remoteConfig.getString("support_email")

    fun getYears(): Int = remoteConfig.getLong("years").toInt()
}