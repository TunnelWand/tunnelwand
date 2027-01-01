package com.tunnelwand.core.model

data class PairingQrPayload(
    val host: String,
    val port: Int,
    val pairingCode: String,
    val name: String? = null,
    /**
     * Lowercase hex SHA-256 of the desktop's self-signed TLS certificate.
     *
     * This is what makes the QR a trust-bootstrapping channel rather than just
     * a convenience: there is no CA to validate the desktop's certificate
     * against, so the phone pins exactly this fingerprint. Null means the QR
     * came from a desktop that predates TLS, and pairing must not proceed —
     * accepting it would mean trusting any certificate.
     */
    val certSha256: String? = null,
)
