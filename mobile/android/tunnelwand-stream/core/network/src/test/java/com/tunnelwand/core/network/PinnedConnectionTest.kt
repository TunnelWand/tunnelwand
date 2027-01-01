package com.tunnelwand.core.network

import com.tunnelwand.core.network.dto.PairRequest
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.math.BigInteger
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Date
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread

/**
 * Pinning against a real TLS server on localhost, so connection reuse and
 * handshakes behave as they do on a device.
 */
class PinnedConnectionTest {

    private val server = TlsServer(DESKTOP)
    private val host = "127.0.0.1"

    @After fun tearDown() = server.close()

    private fun pinnedClient(pin: CertificatePinStore): OkHttpClient =
        OkHttpClient.Builder().pinCertificate(pin).build()

    private fun OkHttpClient.get(path: String): Int =
        newCall(Request.Builder().url("https://$host:${server.port}$path").build()).execute().use { it.code }

    private fun pinFor(identity: Identity?) =
        CertificatePinStore().apply { setPin(identity?.fingerprint) }

    private fun directClient(activePin: CertificatePinStore, provider: BaseUrlProvider): DirectDesktopClient {
        val noAuth = OkHttpClient.Builder()
            .pinCertificate(activePin)
            .addInterceptor(DesktopBaseUrlInterceptor(provider))
            .build()
        val health = OkHttpClient.Builder().pinCertificate(activePin).build()
        return DirectDesktopClient(noAuth, health)
    }

    private val pairRequest = PairRequest(pairingCode = "ABCD-2345", deviceId = "phone")

    @Test
    fun `an unchanged pin keeps using the pooled connection`() {
        val client = pinnedClient(pinFor(DESKTOP))
        assertEquals(200, client.get("/a"))
        assertEquals(200, client.get("/b"))
        assertEquals(1, server.accepted.get())
    }

    // The review finding: a pooled connection skips the handshake, so before
    // the per-request check a changed pin was never looked at.
    @Test
    fun `a pooled connection is refused once the pin no longer matches it`() {
        val pin = pinFor(DESKTOP)
        val client = pinnedClient(pin)
        assertEquals(200, client.get("/a"))

        pin.setPin(OTHER.fingerprint)
        val error = assertThrows(IOException::class.java) { client.get("/b") }

        assertEquals(
            ConnectionErrorMessages.PIN_MISMATCH_PAIRED,
            ConnectionErrorMessages.describe(error, host, server.port, pairing = false),
        )
        assertEquals(listOf("GET /a HTTP/1.1"), server.requests)
    }

    @Test
    fun `clearing the pin refuses the pooled connection too`() {
        val pin = pinFor(DESKTOP)
        val client = pinnedClient(pin)
        assertEquals(200, client.get("/a"))

        pin.clear()

        assertThrows(IOException::class.java) { client.get("/b") }
        assertEquals(1, server.requests.size)
    }

    // A refused pooled connection is retried once on a new one, so a correct
    // new pin doesn't fail just because an old connection was still open.
    @Test
    fun `a new certificate with its matching pin works on the first try`() {
        val pin = pinFor(DESKTOP)
        val client = pinnedClient(pin)
        assertEquals(200, client.get("/a"))

        server.identity.set(RENEWED)
        pin.setPin(RENEWED.fingerprint)

        assertEquals(200, client.get("/b"))
        assertEquals(2, server.accepted.get())
    }

    @Test
    fun `a wrong typed fingerprint never pairs, even with a live connection to that desktop`() {
        val activePin = pinFor(DESKTOP)
        val provider = BaseUrlProvider(activePin).apply { setActiveServer(host, server.port, DESKTOP.fingerprint) }
        val direct = directClient(activePin, provider)
        // The shared client now holds a pooled connection to the desktop.
        val shared = OkHttpClient.Builder().pinCertificate(activePin).build()
        assertEquals(200, shared.get("/api/v1/files"))

        val error = assertThrows(IOException::class.java) {
            runBlocking { direct.pair(host, server.port, OTHER.fingerprint, pairRequest) }
        }

        assertEquals(
            ConnectionErrorMessages.PIN_MISMATCH_PAIRING,
            ConnectionErrorMessages.describe(error, host, server.port, pairing = true),
        )
        assertFalse(server.requests.any { it.startsWith("POST /api/v1/auth/pair") })
        assertEquals(DESKTOP.fingerprint, activePin.requirePin())
    }

    @Test
    fun `the right fingerprint pairs without touching the active server's URL or pin`() {
        val activePin = pinFor(null)
        val provider = BaseUrlProvider(activePin).apply { setActiveServer("192.0.2.1", 1, null) }
        val direct = directClient(activePin, provider)

        val response = runBlocking { direct.pair(host, server.port, DESKTOP.fingerprint, pairRequest) }

        assertEquals("access", response.token)
        assertEquals(listOf("POST /api/v1/auth/pair HTTP/1.1"), server.requests)
        assertNull(activePin.requirePin())
        assertEquals("https://192.0.2.1:1", provider.getBaseUrl())
        // The attempt's connection is closed, not left in a pool.
        assertTrue(server.awaitClosed(1))
    }

    @Test
    fun `pairing waits at most 10 s to connect and other calls keep their timeout`() {
        val provider = BaseUrlProvider(pinFor(null))
        val noAuth = OkHttpClient.Builder()
            .addInterceptor(DesktopBaseUrlInterceptor(provider))
            .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        val direct = DirectDesktopClient(noAuth, noAuth)

        val pairing = direct.pairingClient(DESKTOP.fingerprint)

        assertEquals(10_000, pairing.connectTimeoutMillis)
        assertEquals(30_000, noAuth.connectTimeoutMillis)
        assertFalse(pairing.interceptors.any { it is DesktopBaseUrlInterceptor })
    }

    @Test
    fun `the health probe trusts only the probed server's fingerprint`() {
        val activePin = pinFor(OTHER)
        val direct = directClient(activePin, BaseUrlProvider(activePin))

        assertTrue(direct.isReachable(host, server.port, DESKTOP.fingerprint))

        val wrong = assertThrows(IOException::class.java) {
            direct.isReachable(host, server.port, OTHER.fingerprint)
        }
        assertEquals(
            ConnectionErrorMessages.PIN_MISMATCH_PAIRED,
            ConnectionErrorMessages.describe(wrong, host, server.port, pairing = false),
        )
        val none = assertThrows(IOException::class.java) { direct.isReachable(host, server.port, null) }
        assertEquals(
            ConnectionErrorMessages.NO_PIN,
            ConnectionErrorMessages.describe(none, host, server.port, pairing = false),
        )
        assertEquals(OTHER.fingerprint, activePin.requirePin())
    }

    @Test
    fun `a host that can't form a URL is an IOException`() {
        val direct = directClient(pinFor(null), BaseUrlProvider(pinFor(null)))
        assertThrows(InvalidServerAddressException::class.java) {
            direct.isReachable("10.0.2.2[", 3030, DESKTOP.fingerprint)
        }
        assertThrows(InvalidServerAddressException::class.java) {
            runBlocking { direct.pair("pc%", 3030, DESKTOP.fingerprint, pairRequest) }
        }
    }

    private class Identity(val certificate: X509Certificate, val context: SSLContext) {
        val fingerprint: String get() = CertificatePinStore.fingerprintOf(certificate)
    }

    /** HTTP/1.1 keep-alive over TLS. Each connection uses the identity current when it was accepted. */
    private class TlsServer(initial: Identity) : Closeable {
        val identity = AtomicReference(initial)
        val accepted = AtomicInteger()
        val closed = AtomicInteger()
        val requests = CopyOnWriteArrayList<String>()
        private val sockets = CopyOnWriteArrayList<Socket>()
        private val listener = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        val port: Int = listener.localPort

        init {
            thread(isDaemon = true, name = "tls-test-accept") {
                while (true) {
                    val raw = try { listener.accept() } catch (_: IOException) { break }
                    accepted.incrementAndGet()
                    sockets += raw
                    thread(isDaemon = true) { serve(raw, identity.get()) }
                }
            }
        }

        private fun serve(raw: Socket, identity: Identity) {
            try {
                val tls = identity.context.socketFactory
                    .createSocket(raw, raw.inetAddress.hostAddress, raw.port, true) as SSLSocket
                tls.useClientMode = false
                tls.startHandshake()
                val input = BufferedInputStream(tls.inputStream)
                val output = tls.outputStream
                while (true) {
                    val requestLine = input.readHttpLine() ?: break
                    var length = 0
                    while (true) {
                        val header = input.readHttpLine() ?: return
                        if (header.isEmpty()) break
                        if (header.startsWith("content-length:", ignoreCase = true)) {
                            length = header.substringAfter(':').trim().toInt()
                        }
                    }
                    input.readNBytes(length)
                    requests += requestLine
                    val body = """{"token":"access","expires_in":3600,"refresh_token":"refresh"}"""
                    output.write(
                        ("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n" +
                            "Content-Length: ${body.length}\r\n\r\n$body").toByteArray(),
                    )
                    output.flush()
                }
            } catch (_: IOException) {
                // The client refused the certificate or went away.
            } finally {
                closed.incrementAndGet()
                runCatching { raw.close() }
            }
        }

        fun awaitClosed(count: Int): Boolean {
            val deadline = System.currentTimeMillis() + 5_000
            while (System.currentTimeMillis() < deadline) {
                if (closed.get() >= count) return true
                Thread.sleep(20)
            }
            return false
        }

        override fun close() {
            runCatching { listener.close() }
            sockets.forEach { runCatching { it.close() } }
        }
    }

    private companion object {
        val DESKTOP = identity("desktop")
        val OTHER = identity("other")
        val RENEWED = identity("renewed")

        fun identity(commonName: String): Identity {
            val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            val now = System.currentTimeMillis()
            val holder = JcaX509v3CertificateBuilder(
                X500Name("CN=$commonName"),
                BigInteger.valueOf(now),
                Date(now - 86_400_000),
                Date(now + 86_400_000),
                X500Name("CN=$commonName"),
                keyPair.public,
            ).build(JcaContentSignerBuilder("SHA256withRSA").build(keyPair.private))
            val certificate = JcaX509CertificateConverter().getCertificate(holder)
            val password = "test".toCharArray()
            val keyStore = KeyStore.getInstance("PKCS12").apply {
                load(null, null)
                setKeyEntry("desktop", keyPair.private, password, arrayOf(certificate))
            }
            val keyManagers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
                .apply { init(keyStore, password) }
                .keyManagers
            val context = SSLContext.getInstance("TLS").apply { init(keyManagers, null, SecureRandom()) }
            return Identity(certificate, context)
        }

        fun InputStream.readHttpLine(): String? {
            val line = StringBuilder()
            while (true) {
                val b = read()
                if (b == -1) return if (line.isEmpty()) null else line.toString()
                if (b == '\n'.code) return line.toString().removeSuffix("\r")
                line.append(b.toChar())
            }
        }
    }
}
