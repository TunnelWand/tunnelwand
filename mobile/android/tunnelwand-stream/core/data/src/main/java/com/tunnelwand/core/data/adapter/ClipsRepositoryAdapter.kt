package com.tunnelwand.core.data.adapter

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.database.dao.ServerDao
import com.tunnelwand.core.domain.port.ClipsRepository
import com.tunnelwand.core.model.Clip
import com.tunnelwand.core.model.CropRect
import com.tunnelwand.core.network.BaseUrlProvider
import com.tunnelwand.core.network.TokenManager
import com.tunnelwand.core.network.api.ClipsApi
import com.tunnelwand.core.network.dto.ClipDto
import com.tunnelwand.core.network.dto.CreateClipRequest
import com.tunnelwand.core.network.dto.CropRectDto
import com.tunnelwand.core.network.safeApiCall
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ClipsRepositoryAdapter @Inject constructor(
    private val api: ClipsApi,
    private val baseUrlProvider: BaseUrlProvider,
    private val serverDao: ServerDao,
    private val tokenManager: TokenManager,
) : ClipsRepository {

    override suspend fun listClips(): Result<List<Clip>> {
        return safeApiCall { api.listClips().map(::toDomain) }
    }

    override suspend fun createClip(
        videoId: Long,
        title: String,
        startSecs: Double,
        endSecs: Double,
        crop: CropRect?,
        videoPath: String?,
    ): Result<Clip> {
        return safeApiCall {
            toDomain(
                api.createClip(
                    CreateClipRequest(
                        videoId = videoId,
                        videoPath = videoPath,
                        title = title,
                        startSecs = startSecs,
                        endSecs = endSecs,
                        crop = crop?.let { CropRectDto(it.x, it.y, it.width, it.height) },
                    ),
                ),
            )
        }
    }

    override suspend fun deleteClip(id: Long): Result<Boolean> {
        return safeApiCall { api.deleteClip(id).deleted }
    }

    override suspend fun getClipStreamUrl(id: Long): Result<String> {
        return safeApiCall {
            ensureActiveServer()
            val base = baseUrlProvider.getBaseUrl().trimEnd('/')
            "$base/api/v1/clips/$id/stream"
        }
    }

    private fun toDomain(dto: ClipDto): Clip = Clip(
        id = dto.id,
        videoId = dto.videoId,
        videoName = dto.videoName,
        title = dto.title,
        startSecs = dto.startSecs,
        endSecs = dto.endSecs,
        durationSecs = dto.durationSecs,
        outputPath = dto.outputPath,
        status = dto.status,
        createdAt = dto.createdAt,
    )

    private suspend fun ensureActiveServer() {
        val activeServer = serverDao.getActiveServer()
            ?: throw IllegalStateException("No active paired desktop server")
        val host = activeServer.host.trim().removePrefix("http://").removePrefix("https://")
        baseUrlProvider.setActiveServer(host, activeServer.port, activeServer.certSha256)
        activeServer.authToken
            ?.takeIf { it.isNotBlank() }
            ?.let(tokenManager::setToken)
            ?: tokenManager.clearToken()
    }
}
