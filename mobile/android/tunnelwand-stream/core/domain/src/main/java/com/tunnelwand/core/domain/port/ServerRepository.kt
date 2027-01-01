package com.tunnelwand.core.domain.port

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.model.Server
import kotlinx.coroutines.flow.Flow

interface ServerRepository {

    fun getAllServers(): Flow<List<Server>>

    fun observeActiveServer(): Flow<Server?>

    suspend fun getServerById(id: String): Server?

    suspend fun getActiveServer(): Server?

    suspend fun hasPairedServer(): Boolean

    suspend fun addServer(server: Server)

    suspend fun updateServer(server: Server)

    suspend fun deactivateServer(id: String)

    suspend fun renameServer(id: String, name: String)

    suspend fun deleteServer(id: String)

    suspend fun setActiveServer(id: String)

    /**
     * Pair with a desktop.
     *
     * [certSha256] is the SHA-256 of the desktop's self-signed TLS certificate,
     * taken from the pairing QR — it is what the client pins for the life of
     * the pairing. Pairing fails without it: there is no CA to fall back on,
     * so an unpinned connection could not be validated at all.
     */
    suspend fun pairWithServer(
        host: String,
        port: Int,
        pairingCode: String,
        certSha256: String?,
    ): Result<Server>

    suspend fun checkServerHealth(server: Server): Result<Boolean>
}
