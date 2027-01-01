package com.tunnelwand.core.network

import android.util.Log
import okhttp3.ConnectionPool
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSession
import javax.net.ssl.SSLSocket

/**
 * Makes the client trust only the certificate pinned in [pinStore].
 *
 * Three checks, because each one covers a case the others miss:
 * - [PinnedTrustManager], on every full TLS handshake;
 * - the hostname verifier, after every handshake, including a resumed
 *   session where the trust manager is not called;
 * - [PinnedConnectionInterceptor], on every request, because OkHttp reuses
 *   a pooled connection without any handshake at all.
 *
 * The hostname verifier is replaced, which is not a weakening: the desktop's
 * certificate names whatever IP it had when it was made, and LANs hand out
 * new ones. Identity comes from the pinned certificate.
 *
 * The client gets its own connection pool. Calling this again on a builder
 * from `newBuilder()` replaces the earlier pin and pool.
 */
fun OkHttpClient.Builder.pinCertificate(
    pinStore: CertificatePinStore,
    onMismatch: ((presentedSha256: String) -> Unit)? = null,
): OkHttpClient.Builder {
    val trustManager = PinnedTrustManager(pinStore, onMismatch)
    val sslContext = SSLContext.getInstance("TLS").apply {
        init(null, arrayOf(trustManager), SecureRandom())
    }
    val pool = ConnectionPool()
    networkInterceptors().removeAll { it is PinnedConnectionInterceptor }
    if (interceptors().none { it is FreshConnectionRetryInterceptor }) {
        interceptors().add(0, FreshConnectionRetryInterceptor())
    }
    return connectionPool(pool)
        .sslSocketFactory(sslContext.socketFactory, trustManager)
        .hostnameVerifier { _, session ->
            session.leafCertificate()?.let(pinStore::matches) ?: false
        }
        .addNetworkInterceptor(PinnedConnectionInterceptor(pinStore, pool))
}

/**
 * Checks the pin on every request. A pooled connection is reused without a
 * new handshake, so after the pin changes (another server, or a pairing
 * attempt) a request could otherwise go out over a connection that was only
 * checked against the old pin.
 *
 * On a mismatch nothing is sent: the connection is closed so it is never
 * picked again, idle ones are dropped, and the request fails with
 * [StalePinnedConnectionException]. [FreshConnectionRetryInterceptor] then
 * retries once on a new connection, whose handshake checks the current pin.
 */
class PinnedConnectionInterceptor(
    private val pinStore: CertificatePinStore,
    private val pool: ConnectionPool? = null,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val socket = chain.connection()?.socket()
        if (socket is SSLSocket) {
            val leaf = runCatching { socket.session }.getOrNull()?.leafCertificate()
            if (leaf == null || !pinStore.matches(leaf)) {
                runCatching { socket.close() }
                runCatching { pool?.evictAll() }
                val reason = if (pinStore.requirePin() == null) {
                    NoCertificatePinException()
                } else {
                    CertificatePinMismatchException()
                }
                throw StalePinnedConnectionException(reason)
            }
        }
        return chain.proceed(chain.request())
    }
}

/**
 * A reused connection was made under a different pin. Nothing was sent on it.
 * The cause says whether the pin did not match or there is no pin.
 */
class StalePinnedConnectionException(cause: CertificateException) :
    IOException("Connection does not match the pinned certificate", cause)

/**
 * Retries a request once after [PinnedConnectionInterceptor] refused a reused
 * connection. That connection is closed by then, so the retry opens a new
 * one and its handshake checks the current pin; a wrong certificate still
 * fails there.
 */
class FreshConnectionRetryInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response =
        try {
            chain.proceed(chain.request())
        } catch (_: StalePinnedConnectionException) {
            chain.proceed(chain.request())
        }
}

/** The server's own certificate, or null if the session has none. */
internal fun SSLSession.leafCertificate(): X509Certificate? =
    runCatching { peerCertificates.firstOrNull() as? X509Certificate }.getOrNull()

/**
 * Debug builds log the expected and presented fingerprints on a mismatch.
 * Release builds get null and log nothing.
 */
internal fun debugPinMismatchLog(pinStore: CertificatePinStore): ((String) -> Unit)? =
    if (BuildConfig.DEBUG) {
        { presented -> Log.w(PIN_LOG_TAG, "Pin mismatch: expected ${pinStore.requirePin()}, got $presented") }
    } else {
        null
    }

private const val PIN_LOG_TAG = "TunnelWandTls"
