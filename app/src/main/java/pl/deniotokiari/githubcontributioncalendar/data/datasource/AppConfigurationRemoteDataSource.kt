package pl.deniotokiari.githubcontributioncalendar.data.datasource

import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.FirebaseRemoteConfigSettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import pl.deniotokiari.githubcontributioncalendar.BuildConfig
import kotlin.coroutines.resume

private const val ACTIVATION_TIMEOUT_MS = 10_000L

interface AppConfigurationRemoteDataSource {
    /**
     * Waits for the first fetch-and-activate to finish (success or failure), at most [timeoutMs].
     * If the token is still empty afterwards (e.g. the process started offline), fetches again.
     */
    suspend fun awaitActivation(timeoutMs: Long = ACTIVATION_TIMEOUT_MS)

    fun getRepeatInterval(): Long

    fun getSupportEmail(): String

    fun getGitHubToken(): String

    fun getGitHubUrl(): String

    fun getYears(): Int
}

class FirebaseAppConfigurationRemoteDataSource(
    private val remoteConfig: FirebaseRemoteConfig,
) : AppConfigurationRemoteDataSource {
    private val activation = CompletableDeferred<Unit>()

    init {
        remoteConfig.setConfigSettingsAsync(
            FirebaseRemoteConfigSettings
                .Builder()
                .setMinimumFetchIntervalInSeconds(
                    if (BuildConfig.DEBUG) {
                        0
                    } else {
                        MIN_FETCH_INTERVAL_SECONDS
                    },
                ).build(),
        )

        // Used until the first fetch lands, so a widget added right after install still gets data.
        remoteConfig.setDefaultsAsync(DEFAULTS)

        remoteConfig.fetchAndActivate().addOnCompleteListener { activation.complete(Unit) }
    }

    override suspend fun awaitActivation(timeoutMs: Long) {
        withTimeoutOrNull(timeoutMs) { activation.await() }
        if (getGitHubToken().isEmpty()) {
            withTimeoutOrNull(timeoutMs) {
                suspendCancellableCoroutine { cont ->
                    remoteConfig.fetchAndActivate().addOnCompleteListener {
                        if (cont.isActive) cont.resume(Unit)
                    }
                }
            }
        }
    }

    private companion object {
        const val MIN_FETCH_INTERVAL_SECONDS = 3600L

        // No default for github_token: it must not be in the APK.
        val DEFAULTS: Map<String, Any> =
            mapOf(
                "years" to 1L,
                "repeat_interval" to 6L,
                "github_url" to "https://api.github.com/graphql",
            )
    }

    override fun getRepeatInterval(): Long = remoteConfig.getLong("repeat_interval")

    override fun getSupportEmail(): String = remoteConfig.getString("support_email")

    override fun getGitHubToken(): String = remoteConfig.getString("github_token")

    override fun getGitHubUrl(): String = remoteConfig.getString("github_url")

    override fun getYears(): Int = remoteConfig.getLong("years").toInt()
}
