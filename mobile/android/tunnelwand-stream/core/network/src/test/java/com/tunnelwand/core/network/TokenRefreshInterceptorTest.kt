package com.tunnelwand.core.network

import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test

class TokenRefreshInterceptorTest {

    private class FakeRefresher(private val outcome: TokenRefresh) : TokenRefresher {
        var failures = 0
        override fun refreshAccessToken(): TokenRefresh = outcome
        override fun onRefreshFailed() {
            failures++
        }
    }

    private val tokenManager = TokenManager().apply { setToken("old") }

    /** Answers 401 to the old token and 200 to anything else, without a network. */
    private val desktop = Interceptor { chain ->
        val authorized = chain.request().header("Authorization") != "Bearer old"
        Response.Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(if (authorized) 200 else 401)
            .message("")
            .body("".toResponseBody())
            .build()
    }

    private fun get(refresher: TokenRefresher): Int {
        val client = OkHttpClient.Builder()
            .addInterceptor(
                TokenRefreshInterceptor(BaseUrlProvider(CertificatePinStore()), tokenManager, refresher),
            )
            .addInterceptor(desktop)
            .build()
        val request = Request.Builder()
            .url("${BaseUrlProvider.DEFAULT_BASE_URL}/api/v1/videos")
            .header("Authorization", "Bearer old")
            .build()
        return client.newCall(request).execute().use { it.code }
    }

    @Test
    fun `an expired token is replaced and the request retried`() {
        val refresher = FakeRefresher(TokenRefresh.Refreshed("new"))

        assertEquals(200, get(refresher))
        assertEquals(0, refresher.failures)
    }

    @Test
    fun `a rejected refresh ends the session`() {
        val refresher = FakeRefresher(TokenRefresh.Rejected)

        assertEquals(401, get(refresher))
        assertEquals(1, refresher.failures)
    }

    @Test
    fun `a desktop that cannot be asked keeps the session`() {
        val refresher = FakeRefresher(TokenRefresh.Unavailable)

        assertEquals(401, get(refresher))
        assertEquals(0, refresher.failures)
    }
}
