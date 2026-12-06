package pl.deniotokiari.githubcontributioncalendar.network

import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import org.junit.Assert.assertEquals
import org.junit.Test

class AuthorizationInterceptorTest {
    private fun run(
        token: () -> String,
        url: () -> String,
    ): Request {
        lateinit var sent: Request
        val chain =
            object : Interceptor.Chain {
                val original = Request.Builder().url("https://api.github.com/graphql").build()

                override fun request() = original

                override fun proceed(request: Request): Response {
                    sent = request
                    return Response
                        .Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .build()
                }

                override fun connection() = null

                override fun call() = throw UnsupportedOperationException()

                override fun connectTimeoutMillis() = 0

                override fun withConnectTimeout(
                    timeout: Int,
                    unit: java.util.concurrent.TimeUnit,
                ) = this

                override fun readTimeoutMillis() = 0

                override fun withReadTimeout(
                    timeout: Int,
                    unit: java.util.concurrent.TimeUnit,
                ) = this

                override fun writeTimeoutMillis() = 0

                override fun withWriteTimeout(
                    timeout: Int,
                    unit: java.util.concurrent.TimeUnit,
                ) = this
            }
        AuthorizationInterceptor(token, url).intercept(chain)
        return sent
    }

    @Test
    fun `given a token provider, when intercepting, then the header uses the current value`() {
        var token = "first"

        assertEquals("Bearer first", run({ token }, { "" }).header("Authorization"))

        token = "rotated"
        assertEquals("Bearer rotated", run({ token }, { "" }).header("Authorization"))
    }

    @Test
    fun `given a configured url, when intercepting, then the request url is rewritten`() {
        val request = run({ "t" }, { "https://example.com/graphql" })

        assertEquals("https://example.com/graphql", request.url.toString())
    }

    @Test
    fun `given an empty url, when intercepting, then the original url is kept`() {
        val request = run({ "t" }, { "" })

        assertEquals("https://api.github.com/graphql", request.url.toString())
    }
}
