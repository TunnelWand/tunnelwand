package com.tunnelwand.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "servers")
data class ServerEntity(
    @PrimaryKey
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    @ColumnInfo(name = "is_paired")
    val isPaired: Boolean = false,
    @ColumnInfo(name = "is_active")
    val isActive: Boolean = false,
    @ColumnInfo(name = "last_connected")
    val lastConnected: Long? = null,
    @ColumnInfo(name = "pairing_code")
    val pairingCode: String? = null,
    @ColumnInfo(name = "auth_token")
    val authToken: String? = null,
    @ColumnInfo(name = "refresh_token")
    val refreshToken: String? = null,
    /**
     * Lowercase hex SHA-256 of the desktop's self-signed TLS certificate,
     * learned from the pairing QR and pinned for the life of the pairing.
     *
     * Null for servers paired before TLS existed — those predate the pin and
     * cannot be trusted over HTTPS, so they are treated as needing a re-pair
     * rather than silently falling back to plaintext.
     */
    @ColumnInfo(name = "cert_sha256")
    val certSha256: String? = null,
)
