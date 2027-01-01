package com.tunnelwand.core.model

import kotlinx.datetime.Instant
import kotlinx.serialization.Serializable

@Serializable
data class Server(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val isPaired: Boolean = false,
    val isActive: Boolean = false,
    val lastConnected: Instant? = null,
    val pairingCode: String? = null,
    /**
     * Lowercase hex SHA-256 of the desktop's self-signed TLS certificate,
     * learned from the pairing QR. Null for servers paired before TLS existed;
     * those need re-pairing before they can be reached.
     */
    val certSha256: String? = null,
) {
    val baseUrl: String
        get() = "https://$host:$port"

    /** False for a server paired before certificate pinning existed. */
    val hasPinnedCertificate: Boolean
        get() = !certSha256.isNullOrBlank()
}
