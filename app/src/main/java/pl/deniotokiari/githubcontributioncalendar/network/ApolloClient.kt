package pl.deniotokiari.githubcontributioncalendar.network

import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.network.okHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response

private const val FALLBACK_SERVER_URL = "https://api.github.com/graphql"

/**
 * Builds the client. The token and URL come from [tokenProvider] / [urlProvider] on every request,
 * so a value rotated in Remote Config applies without restarting the app.
 */
fun createApolloClient(
    tokenProvider: () -> String,
    urlProvider: () -> String,
): ApolloClient =
    ApolloClient
        .Builder()
        .serverUrl(FALLBACK_SERVER_URL)
        .okHttpClient(
            OkHttpClient
                .Builder()
                .addInterceptor(AuthorizationInterceptor(tokenProvider, urlProvider))
                .build(),
        ).build()

internal class AuthorizationInterceptor(
    private val tokenProvider: () -> String,
    private val urlProvider: () -> String,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val request =
            original
                .newBuilder()
                .apply {
                    urlProvider().toHttpUrlOrNull()?.let { url(it) }
                    header("Authorization", "Bearer ${tokenProvider()}")
                }.build()

        return chain.proceed(request)
    }
}
