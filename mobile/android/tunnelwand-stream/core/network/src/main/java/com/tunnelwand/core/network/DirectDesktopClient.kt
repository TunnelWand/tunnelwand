package com.tunnelwand.core.network

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import com.tunnelwand.core.network.api.AuthApi
import com.tunnelwand.core.network.di.HealthCheck
import com.tunnelwand.core.network.di.NetworkModule
import com.tunnelwand.core.network.di.NoAuth
import com.tunnelwand.core.network.dto.PairRequest
import com.tunnelwand.core.network.dto.PairResponse
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Talks to one desktop at an explicit address, trusting only the fingerprint
 * passed in. It never reads or changes the active server's URL or pin.
 *
 * Each call gets a fresh client with its own pin and connection pool, so the
 * TLS handshake always runs against that fingerprint: a pooled connection
 * made for another server (or an earlier attempt) can't be reused, and
 * nothing that changes the active server mid-call can affect the check.
 */
@Singleton
class DirectDesktopClient @Inject constructor(
    @NoAuth private val noAuthClient: OkHttpClient,
    @HealthCheck private val healthCheckClient: OkHttpClient,
) {

    /**
     * `POST /api/v1/auth/pair` on [host]:[port]. Fails (with
     * [CertificatePinMismatchException] in the cause chain) unless the
     * certificate that answers matches [fingerprint].
     */
    suspend fun pair(host: String, port: Int, fingerprint: String, request: PairRequest): PairResponse {
        val client = pairingClient(fingerprint)
        try {
            val api = Retrofit.Builder()
                .baseUrl(baseUrl(host, port))
                .client(client)
                .addConverterFactory(NetworkModule.json.asConverterFactory("application/json".toMediaType()))
                .build()
                .create(AuthApi::class.java)
            return api.pair(request)
        } finally {
            client.connectionPool.evictAll()
        }
    }

    /**
     * `GET /health` on [host]:[port], trusting only [fingerprint]. True when
     * the desktop answers; 503 counts, since it means up but degraded.
     * Throws an IOException when it can't be reached or isn't the pinned one.
     */
    fun isReachable(host: String, port: Int, fingerprint: String?): Boolean {
        val client = healthCheckClient.newBuilder()
            .pinnedTo(fingerprint)
            .build()
        try {
            val url = baseUrl(host, port).newBuilder().addPathSegment("health").build()
            val request = Request.Builder().url(url).get().build()
            return client.newCall(request).execute().use { response ->
                response.isSuccessful || response.code == 503
            }
        } finally {
            client.connectionPool.evictAll()
        }
    }

    internal fun pairingClient(fingerprint: String): OkHttpClient =
        noAuthClient.newBuilder()
            .apply { interceptors().removeAll { it is DesktopBaseUrlInterceptor } }
            .pinnedTo(fingerprint)
            .connectTimeout(PAIR_CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()

    private fun OkHttpClient.Builder.pinnedTo(fingerprint: String?): OkHttpClient.Builder {
        val pin = CertificatePinStore().apply { setPin(fingerprint) }
        return pinCertificate(pin, debugPinMismatchLog(pin))
    }

    private fun baseUrl(host: String, port: Int): HttpUrl =
        try {
            HttpUrl.Builder().scheme("https").host(host).port(port).build()
        } catch (e: IllegalArgumentException) {
            throw InvalidServerAddressException("$host:$port", e)
        }

    companion object {
        /**
         * A desktop on the same LAN accepts a connection in milliseconds, so
         * waiting the default 30 s only delays saying the address is wrong.
         */
        const val PAIR_CONNECT_TIMEOUT_SECONDS = 10L
    }
}
