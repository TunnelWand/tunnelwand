package com.tunnelwand.core.data.adapter

import android.content.Context
import android.os.Build
import android.provider.Settings
import com.tunnelwand.core.common.CertificateFingerprint
import com.tunnelwand.core.common.PairingCode
import com.tunnelwand.core.common.Result
import com.tunnelwand.core.common.ServerAddress
import com.tunnelwand.core.database.dao.ServerDao
import com.tunnelwand.core.database.entity.ServerEntity
import com.tunnelwand.core.datastore.PreferencesManager
import com.tunnelwand.core.domain.port.ServerRepository
import com.tunnelwand.core.model.Server
import com.tunnelwand.core.network.BaseUrlProvider
import com.tunnelwand.core.network.ConnectionErrorMessages
import com.tunnelwand.core.network.DeviceIdentity
import com.tunnelwand.core.network.DirectDesktopClient
import com.tunnelwand.core.network.TokenManager
import com.tunnelwand.core.network.dto.PairRequest
import com.tunnelwand.core.network.safeApiCall
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.Instant

@Singleton
class ServerRepositoryAdapter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val serverDao: ServerDao,
    private val tokenManager: TokenManager,
    private val baseUrlProvider: BaseUrlProvider,
    private val directClient: DirectDesktopClient,
    private val deviceIdentity: DeviceIdentity,
    private val preferencesManager: PreferencesManager,
    private val vpnStatus: VpnStatus,
) : ServerRepository {

    /**
     * Held while the active row changes in the database and the shared base
     * URL and pin follow it, so a late write can't point them back at a
     * server that is no longer active.
     */
    private val endpointLock = Mutex()

    override fun getAllServers(): Flow<List<Server>> {
        return serverDao.getAllServers().map { entities ->
            entities.map { it.toDomain() }
        }
    }

    override fun observeActiveServer(): Flow<Server?> {
        return serverDao.observeActiveServer().map { it?.toDomain() }
    }

    override suspend fun getServerById(id: String): Server? {
        return serverDao.getServerById(id)?.toDomain()
    }

    override suspend fun getActiveServer(): Server? {
        return serverDao.getActiveServer()?.toDomain()
    }

    override suspend fun hasPairedServer(): Boolean {
        return serverDao.countPairedServers() > 0
    }

    override suspend fun addServer(server: Server) {
        serverDao.insertServer(server.toEntity())
    }

    override suspend fun updateServer(server: Server) {
        val existing = serverDao.getServerById(server.id)
        serverDao.updateServer(
            server.toEntity(
                authToken = existing?.authToken,
                refreshToken = existing?.refreshToken,
            )
        )
    }

    override suspend fun deactivateServer(id: String) {
        val existing = serverDao.getServerById(id) ?: return
        serverDao.updateServer(existing.copy(isActive = false))
    }

    override suspend fun renameServer(id: String, name: String) {
        val existing = serverDao.getServerById(id) ?: return
        serverDao.updateServer(existing.copy(name = name))
    }

    override suspend fun deleteServer(id: String) {
        serverDao.deleteServerById(id)
    }

    override suspend fun setActiveServer(id: String) {
        endpointLock.withLock {
            serverDao.deactivateAllServers()
            serverDao.setActiveServer(id)
            val server = serverDao.getServerById(id) ?: return
            // Sets the URL and the pin together, so a server stored before pinning
            // existed (no fingerprint) fails closed rather than being checked
            // against the previous server's certificate.
            baseUrlProvider.setActiveServer(server.host, server.port, server.certSha256)
            server.authToken
                ?.takeIf { it.isNotBlank() }
                ?.let { tokenManager.setToken(it) }
                ?: tokenManager.clearToken()
        }
    }

    override suspend fun pairWithServer(
        host: String,
        port: Int,
        pairingCode: String,
        certSha256: String?,
    ): Result<Server> {
        val normalizedHost = host.trim()
        if (normalizedHost.isBlank()) {
            return Result.Error(
                IllegalArgumentException("Server IP address is required."),
                "Server IP address is required.",
            )
        }
        // Checked again here (the forms and QR parser already do) so no caller
        // can hand the URL builder a host it would reject.
        if (!ServerAddress.isValidHost(normalizedHost) || port !in 1..65535) {
            return Result.Error(
                IllegalArgumentException("Invalid server address."),
                ConnectionErrorMessages.INVALID_ADDRESS,
            )
        }
        val normalizedPairingCode = PairingCode.normalize(pairingCode)
            ?: return Result.Error(
                IllegalArgumentException("Invalid pairing code format. Use ${PairingCode.DISPLAY_PATTERN}."),
                "Invalid pairing code format. Use ${PairingCode.DISPLAY_PATTERN}.",
            )
        // Without a pinned fingerprint there is nothing to validate the
        // desktop's self-signed certificate against, and the TLS handshake
        // would fail anyway. Refuse here so the user gets an explanation
        // rather than a connection error.
        val normalizedFingerprint = CertificateFingerprint.normalize(certSha256)
            ?: return Result.Error(
                IllegalArgumentException("Missing certificate fingerprint."),
                "This pairing code came from an older desktop version. Update the " +
                    "desktop app and scan the QR code again.",
            )

        // The request goes to the typed address over a client pinned to the
        // typed fingerprint. The active server's URL and pin are only switched
        // after the desktop accepted the code, so a failed attempt changes
        // nothing and nothing else can change the pin this attempt checks.
        val result = safeApiCall {
            val response = directClient.pair(
                normalizedHost,
                port,
                normalizedFingerprint,
                createPairRequest(normalizedPairingCode),
            )

            val server = Server(
                id = UUID.randomUUID().toString(),
                name = "$normalizedHost:$port",
                host = normalizedHost,
                port = port,
                isPaired = true,
                isActive = true,
                pairingCode = normalizedPairingCode,
                certSha256 = normalizedFingerprint,
            )

            endpointLock.withLock {
                serverDao.deactivateAllServers()
                serverDao.insertServer(
                    server.toEntity(
                        authToken = response.token,
                        refreshToken = response.refreshToken,
                    )
                )
                baseUrlProvider.setActiveServer(normalizedHost, port, normalizedFingerprint)
                tokenManager.setToken(response.token)
            }

            server
        }
        return result.withFriendlyMessage(normalizedHost, port, pairing = true)
    }

    override suspend fun checkServerHealth(server: Server): Result<Boolean> {
        val host = server.host.trim().removePrefix("http://").removePrefix("https://").trimEnd('/')
        // Requests elsewhere rely on this to aim the shared client at the
        // active server after launch. The probe itself doesn't use it.
        syncActiveEndpoint()
        // Runs on the IO dispatcher (safeApiCall's default). Pinned to this
        // server's own fingerprint on its own client, so probing another saved
        // server never changes what the shared client trusts.
        val result = safeApiCall {
            directClient.isReachable(host, server.port, server.certSha256)
        }
        return result.withFriendlyMessage(host, server.port, pairing = false)
    }

    /** Points the shared base URL and pin at the server that is active in the database. */
    private suspend fun syncActiveEndpoint() {
        endpointLock.withLock {
            val active = serverDao.getActiveServer() ?: return
            val host = active.host.trim().removePrefix("http://").removePrefix("https://")
            baseUrlProvider.setActiveServer(host, active.port, active.certSha256)
        }
    }

    /** Swaps raw transport text ("failed to connect to /10.0.2.2 ...") for a short message. */
    private fun <T> Result<T>.withFriendlyMessage(host: String, port: Int, pairing: Boolean): Result<T> =
        if (this is Result.Error) {
            copy(message = ConnectionErrorMessages.describe(exception, host, port, pairing, message, vpnStatus.isActive()))
        } else {
            this
        }

    private fun ServerEntity.toDomain(): Server = Server(
        id = id,
        name = name,
        host = host,
        port = port,
        isPaired = isPaired && !authToken.isNullOrBlank(),
        isActive = isActive,
        lastConnected = lastConnected?.let { Instant.fromEpochMilliseconds(it) },
        pairingCode = pairingCode,
        certSha256 = certSha256,
    )

    private fun Server.toEntity(
        authToken: String? = null,
        refreshToken: String? = null,
    ): ServerEntity = ServerEntity(
        id = id,
        name = name,
        host = host,
        port = port,
        isPaired = isPaired,
        isActive = isActive,
        lastConnected = lastConnected?.toEpochMilliseconds(),
        pairingCode = pairingCode,
        authToken = authToken,
        refreshToken = refreshToken,
        certSha256 = certSha256,
    )

    private suspend fun createPairRequest(pairingCode: String): PairRequest {
        return PairRequest(
            pairingCode = pairingCode,
            deviceId = deviceIdentity.deviceId,
            deviceSecret = deviceIdentity.deviceSecret,
            deviceName = resolveDeviceName(),
            manufacturer = Build.MANUFACTURER.takeIf { it.isNotBlank() },
            model = Build.MODEL.takeIf { it.isNotBlank() },
            androidVersion = Build.VERSION.RELEASE.takeIf { it.isNotBlank() },
            sdkInt = Build.VERSION.SDK_INT,
        )
    }


    /**
     * The name this device pairs under: whatever the user set in Settings,
     * falling back to the hardware name. Without this a device could only ever
     * appear as "MANUFACTURER MODEL" (e.g. "Google sdk_gphone64_x86_64").
     */
    private suspend fun resolveDeviceName(): String =
        preferencesManager.deviceName.first()?.takeIf { it.isNotBlank() }
            ?: getAndroidDeviceName()

    private fun getAndroidDeviceName(): String {
        val parts = listOf(Build.MANUFACTURER, Build.MODEL)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
        return parts.joinToString(" ").ifBlank { "Android Device" }
    }

}
