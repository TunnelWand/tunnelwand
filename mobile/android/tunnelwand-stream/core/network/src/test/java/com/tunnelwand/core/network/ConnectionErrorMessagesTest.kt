package com.tunnelwand.core.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException

class ConnectionErrorMessagesTest {

    private fun describe(error: Throwable, pairing: Boolean = true, fallback: String? = null) =
        ConnectionErrorMessages.describe(error, "10.0.2.2", 38444, pairing, fallback)

    // Conscrypt wraps what the trust manager throws in an SSLHandshakeException.
    private fun handshake(cause: Throwable) =
        SSLHandshakeException(cause.message).apply { initCause(cause) }

    @Test
    fun `a pin mismatch gets the fixed message, never a fingerprint`() {
        val presented = "734b7d1d9fa09e7c9e0b6aedc7e029f78eac0220d302a0daf3ac02541fa7ba48"
        val raw = SSLHandshakeException("Expected x, got $presented").apply {
            initCause(CertificatePinMismatchException())
        }

        val message = describe(raw)

        assertEquals(ConnectionErrorMessages.PIN_MISMATCH_PAIRING, message)
        assertFalse(message.contains(presented))
        assertTrue(message.contains("Pair screen"))
        assertEquals(ConnectionErrorMessages.PIN_MISMATCH_PAIRED, describe(raw, pairing = false))
    }

    // What OkHttp throws when our hostname verifier refuses a resumed session.
    // Its text names the certificate that answered, so it must not be shown.
    @Test
    fun `a refused certificate after a resumed session is a pin mismatch`() {
        val raw = SSLPeerUnverifiedException("Hostname 10.0.2.2 not verified:\n    certificate: sha256/abc=")
        assertEquals(ConnectionErrorMessages.PIN_MISMATCH_PAIRING, describe(raw))
        assertEquals(ConnectionErrorMessages.PIN_MISMATCH_PAIRED, describe(raw, pairing = false))
    }

    @Test
    fun `a refused pooled connection is a pin mismatch, or no pin`() {
        assertEquals(
            ConnectionErrorMessages.PIN_MISMATCH_PAIRING,
            describe(StalePinnedConnectionException(CertificatePinMismatchException())),
        )
        assertEquals(
            ConnectionErrorMessages.NO_PIN,
            describe(StalePinnedConnectionException(NoCertificatePinException())),
        )
    }

    @Test
    fun `no pin asks to pair again`() {
        assertEquals(ConnectionErrorMessages.NO_PIN, describe(handshake(NoCertificatePinException())))
    }

    @Test
    fun `connect failures and timeouts become a short can't-reach message`() {
        val expected = ConnectionErrorMessages.unreachable("10.0.2.2", 38444)
        listOf(
            ConnectException("Failed to connect to /10.0.2.2:38444"),
            SocketTimeoutException(
                "failed to connect to /10.255.255.1 (port 38444) from /10.0.2.16 (port 4242) after 30000ms",
            ),
            NoRouteToHostException("Host unreachable"),
            IOException("unexpected end of stream"),
        ).forEach { assertEquals(expected, describe(it)) }
        assertTrue(expected.contains("10.0.2.2:38444"))
        assertTrue(expected.contains("same Wi-Fi"))
        assertFalse(expected.contains("30000ms"))
    }

    @Test
    fun `an unknown host says to check the address`() {
        val message = ConnectionErrorMessages.describe(
            UnknownHostException("Unable to resolve host \"nope.invalid\": No address associated with hostname"),
            "nope.invalid", 3030, pairing = true,
        )
        assertEquals(ConnectionErrorMessages.unknownHost("nope.invalid"), message)
        assertFalse(message.contains("Unable to resolve host"))
    }

    @Test
    fun `an unusable address says so`() {
        val error = IOException("canceled", InvalidServerAddressException("https://10.0.2.2[:38444"))
        assertEquals(ConnectionErrorMessages.INVALID_ADDRESS, describe(error))
    }

    @Test
    fun `a TLS failure that is not about the pin points at the address and port`() {
        assertEquals(
            ConnectionErrorMessages.notTunnelWand("10.0.2.2", 38444),
            describe(SSLHandshakeException("Unable to parse TLS packet header")),
        )
    }

    @Test
    fun `server answers keep the server's own message`() {
        assertEquals(
            "Invalid or expired pairing code",
            describe(IllegalStateException("HTTP 401"), fallback = "Invalid or expired pairing code"),
        )
        assertEquals(
            "Couldn't connect to the desktop. Try again.",
            describe(IllegalStateException("HTTP 500"), fallback = " "),
        )
    }

    @Test
    fun `an unanswered connection mentions the VPN when one is on`() {
        listOf(SocketTimeoutException(), ConnectException(), UnknownHostException(), IOException()).forEach {
            val plain = describe(it)
            val message = ConnectionErrorMessages.describe(it, "10.0.2.2", 38444, true, vpnActive = true)

            assertFalse(plain.contains("VPN"))
            assertEquals("$plain ${ConnectionErrorMessages.VPN_HINT}", message)
        }
    }

    @Test
    fun `a desktop that did answer is not blamed on the VPN`() {
        listOf(handshake(CertificatePinMismatchException()), SSLHandshakeException("bad")).forEach {
            val message = ConnectionErrorMessages.describe(it, "10.0.2.2", 38444, true, vpnActive = true)

            assertFalse(message.contains("VPN"))
        }
    }
}
