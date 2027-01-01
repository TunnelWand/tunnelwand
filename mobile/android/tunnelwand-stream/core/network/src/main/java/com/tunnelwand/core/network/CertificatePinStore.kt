package com.tunnelwand.core.network

import com.tunnelwand.core.common.CertificateFingerprint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The SHA-256 fingerprint of the desktop certificate we are currently willing
 * to talk to.
 *
 * The desktop serves HTTPS with a certificate it signs itself, so there is no
 * CA that can vouch for it. Instead the fingerprint travels out of band in the
 * pairing QR, and from then on exactly one certificate is acceptable. That is
 * strictly stronger than public-CA validation here: it pins one key rather
 * than trusting several hundred roots, none of which should ever be issuing
 * for a machine on your LAN anyway.
 *
 * Held separately from [BaseUrlProvider] but updated in lockstep with it — the
 * pin has to change when the active server does.
 */
@Singleton
class CertificatePinStore @Inject constructor() {

    private val _pinnedSha256 = MutableStateFlow<String?>(null)

    /** Null when no server is active, or when the active one predates pinning. */
    val pinnedSha256: StateFlow<String?> = _pinnedSha256.asStateFlow()

    fun setPin(sha256: String?) {
        _pinnedSha256.value = sha256?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
    }

    fun clear() {
        _pinnedSha256.value = null
    }

    fun requirePin(): String? = _pinnedSha256.value

    /**
     * Whether [certificate] is the one we pinned.
     *
     * Compared with [MessageDigest.isEqual] rather than [String.equals]: the
     * fingerprint is not a secret, but constant-time comparison costs nothing
     * here and keeps the habit.
     */
    fun matches(certificate: X509Certificate): Boolean {
        val pin = _pinnedSha256.value ?: return false
        return MessageDigest.isEqual(
            fingerprintOf(certificate).toByteArray(),
            pin.toByteArray(),
        )
    }

    companion object {
        /** Lowercase hex SHA-256 over the certificate's DER encoding. */
        fun fingerprintOf(certificate: X509Certificate): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(certificate.encoded)
            return digest.joinToString("") { "%02x".format(it) }
        }

        /**
         * Same rules as [CertificateFingerprint.normalize] (one definition, so
         * the two can't drift). Null means "no pin", never "any certificate".
         */
        fun normalize(raw: String?): String? = CertificateFingerprint.normalize(raw)
    }
}

/**
 * The server answered with a certificate other than the pinned one.
 *
 * The message deliberately names neither fingerprint: it can end up in front
 * of the user, and showing what answered invites them to copy it and trust
 * the wrong computer.
 */
class CertificatePinMismatchException :
    CertificateException("Server certificate does not match the pinned fingerprint")

/** No fingerprint is pinned for the active server, so nothing can be trusted. */
class NoCertificatePinException :
    CertificateException("No pinned certificate for this server. Pair with the desktop again to trust it.")

/**
 * Trusts exactly the certificate whose fingerprint is in [pinStore], and
 * nothing else.
 *
 * Deliberately does **not** consult the system trust store: a public CA has no
 * business vouching for a machine on the local network, and accepting one
 * would reintroduce the attack pinning exists to prevent.
 *
 * [onMismatch] gets the fingerprint that was presented, for debug logging
 * only. It is null in release builds.
 */
class PinnedTrustManager(
    private val pinStore: CertificatePinStore,
    private val onMismatch: ((presentedSha256: String) -> Unit)? = null,
) : javax.net.ssl.X509TrustManager {

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        // This client never presents a certificate, so it is never asked to
        // validate one. Refuse rather than silently accept.
        throw CertificateException("TunnelWand does not act as a TLS server")
    }

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        val leaf = chain?.firstOrNull()
            ?: throw CertificateException("Server presented no certificate")

        if (pinStore.requirePin() == null) throw NoCertificatePinException()

        if (!pinStore.matches(leaf)) {
            onMismatch?.let { report -> runCatching { report(CertificatePinStore.fingerprintOf(leaf)) } }
            throw CertificatePinMismatchException()
        }
    }

    /**
     * Empty on purpose: an empty issuer list means "no CA-issued client
     * certificates are acceptable", which is correct — the pin is the only
     * thing that grants trust.
     */
    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}
