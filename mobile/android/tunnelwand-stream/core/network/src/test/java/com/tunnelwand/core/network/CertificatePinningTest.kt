package com.tunnelwand.core.network

import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Date

/**
 * These are the checks that decide whether a connection is trusted, so they
 * run against real generated certificates rather than mocks — a mock could not
 * catch a mistake in how the DER bytes are hashed.
 */
class CertificatePinningTest {

    private fun generateCertificate(commonName: String = "tunnelwand-test"): X509Certificate {
        val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val now = System.currentTimeMillis()
        val builder = JcaX509v3CertificateBuilder(
            X500Name("CN=$commonName"),
            BigInteger.valueOf(now),
            Date(now - 86_400_000),
            Date(now + 86_400_000),
            X500Name("CN=$commonName"),
            keyPair.public,
        )
        val signer = JcaContentSignerBuilder("SHA256withRSA").build(keyPair.private)
        return JcaX509CertificateConverter().getCertificate(builder.build(signer))
    }

    @Test
    fun `fingerprint is lowercase hex sha-256 of the DER encoding`() {
        val certificate = generateCertificate()

        val fingerprint = CertificatePinStore.fingerprintOf(certificate)

        val expected = java.security.MessageDigest.getInstance("SHA-256")
            .digest(certificate.encoded)
            .joinToString("") { "%02x".format(it) }
        assertEquals(expected, fingerprint)
        assertEquals(64, fingerprint.length)
    }

    @Test
    fun `matches only the pinned certificate`() {
        val pinned = generateCertificate("pinned")
        val other = generateCertificate("other")
        val store = CertificatePinStore()
        store.setPin(CertificatePinStore.fingerprintOf(pinned))

        assertTrue(store.matches(pinned))
        assertFalse(store.matches(other))
    }

    @Test
    fun `with no pin set nothing matches`() {
        val certificate = generateCertificate()
        val store = CertificatePinStore()

        assertNull(store.requirePin())
        assertFalse(store.matches(certificate))
    }

    @Test
    fun `a blank pin is treated as no pin`() {
        val store = CertificatePinStore()

        store.setPin("   ")

        assertNull(store.requirePin())
    }

    @Test
    fun `pins are normalised to lowercase`() {
        val certificate = generateCertificate()
        val store = CertificatePinStore()

        store.setPin(CertificatePinStore.fingerprintOf(certificate).uppercase())

        assertTrue(store.matches(certificate))
    }

    // =========================================================================
    // PinnedTrustManager — the part that actually refuses a connection.
    // =========================================================================

    @Test
    fun `trust manager accepts the pinned certificate`() {
        val certificate = generateCertificate()
        val store = CertificatePinStore()
        store.setPin(CertificatePinStore.fingerprintOf(certificate))

        // Must not throw.
        PinnedTrustManager(store).checkServerTrusted(arrayOf(certificate), "RSA")
    }

    @Test
    fun `trust manager rejects a different certificate`() {
        val store = CertificatePinStore()
        store.setPin(CertificatePinStore.fingerprintOf(generateCertificate("pinned")))

        assertThrows(CertificateException::class.java) {
            PinnedTrustManager(store).checkServerTrusted(arrayOf(generateCertificate("mitm")), "RSA")
        }
    }

    /**
     * The rejection text can reach the screen, so it must not show which
     * certificate answered: users would copy it and pair with the wrong machine.
     */
    @Test
    fun `mismatch error names neither fingerprint`() {
        val pinned = generateCertificate("pinned")
        val mitm = generateCertificate("mitm")
        val store = CertificatePinStore()
        store.setPin(CertificatePinStore.fingerprintOf(pinned))

        val error = assertThrows(CertificatePinMismatchException::class.java) {
            PinnedTrustManager(store).checkServerTrusted(arrayOf(mitm), "RSA")
        }

        val message = error.message.orEmpty()
        assertFalse(message.contains(CertificatePinStore.fingerprintOf(mitm)))
        assertFalse(message.contains(CertificatePinStore.fingerprintOf(pinned)))
    }

    @Test
    fun `mismatch hook sees the presented fingerprint and the connection is still refused`() {
        val pinned = generateCertificate("pinned")
        val mitm = generateCertificate("mitm")
        val store = CertificatePinStore()
        store.setPin(CertificatePinStore.fingerprintOf(pinned))
        var reported: String? = null

        assertThrows(CertificatePinMismatchException::class.java) {
            PinnedTrustManager(store) { reported = it }.checkServerTrusted(arrayOf(mitm), "RSA")
        }
        assertEquals(CertificatePinStore.fingerprintOf(mitm), reported)
    }

    @Test
    fun `a throwing mismatch hook cannot turn a refusal into trust`() {
        val store = CertificatePinStore()
        store.setPin(CertificatePinStore.fingerprintOf(generateCertificate("pinned")))

        assertThrows(CertificatePinMismatchException::class.java) {
            PinnedTrustManager(store) { error("log failed") }
                .checkServerTrusted(arrayOf(generateCertificate("mitm")), "RSA")
        }
    }

    @Test
    fun `pin store normalize accepts the desktop's grouped form`() {
        val certificate = generateCertificate()
        val fingerprint = CertificatePinStore.fingerprintOf(certificate)
        val grouped = fingerprint.uppercase().chunked(4).joinToString(" ")

        assertEquals(fingerprint, CertificatePinStore.normalize(grouped))
        assertNull(CertificatePinStore.normalize(fingerprint.drop(1)))
    }

    /**
     * The failure that matters most: with no pin the client must refuse, not
     * fall back to the system trust store.
     */
    @Test
    fun `trust manager rejects everything when no pin is set`() {
        val store = CertificatePinStore()

        assertThrows(NoCertificatePinException::class.java) {
            PinnedTrustManager(store).checkServerTrusted(arrayOf(generateCertificate()), "RSA")
        }
    }

    @Test
    fun `trust manager rejects an empty or missing chain`() {
        val store = CertificatePinStore()
        store.setPin(CertificatePinStore.fingerprintOf(generateCertificate()))
        val manager = PinnedTrustManager(store)

        assertThrows(CertificateException::class.java) {
            manager.checkServerTrusted(emptyArray(), "RSA")
        }
        assertThrows(CertificateException::class.java) {
            manager.checkServerTrusted(null, "RSA")
        }
    }

    /**
     * An empty issuer list is the correct answer, not an oversight: trust here
     * comes from the pin, so no CA-issued client certificate is acceptable.
     */
    @Test
    fun `trust manager accepts no certificate authorities`() {
        assertEquals(0, PinnedTrustManager(CertificatePinStore()).acceptedIssuers.size)
    }

    @Test
    fun `clearing the pin closes the connection off again`() {
        val certificate = generateCertificate()
        val store = CertificatePinStore()
        store.setPin(CertificatePinStore.fingerprintOf(certificate))

        store.clear()

        assertFalse(store.matches(certificate))
        assertThrows(CertificateException::class.java) {
            PinnedTrustManager(store).checkServerTrusted(arrayOf(certificate), "RSA")
        }
    }
}
