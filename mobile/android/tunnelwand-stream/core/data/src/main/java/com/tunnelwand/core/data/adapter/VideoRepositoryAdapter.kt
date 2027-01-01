package com.tunnelwand.core.data.adapter

import com.tunnelwand.core.domain.rule.SharedPath
import com.tunnelwand.core.common.runCatchingCancellable
import timber.log.Timber
import com.tunnelwand.core.common.Result
import com.tunnelwand.core.database.dao.ServerDao
import com.tunnelwand.core.database.dao.WatchHistoryDao
import com.tunnelwand.core.database.entity.WatchHistoryEntity
import com.tunnelwand.core.domain.port.VideoRepository
import com.tunnelwand.core.model.Chapter
import com.tunnelwand.core.model.SavedProgress
import com.tunnelwand.core.model.Subtitle
import com.tunnelwand.core.model.Video
import com.tunnelwand.core.model.WatchHistoryItem
import com.tunnelwand.core.network.BaseUrlProvider
import com.tunnelwand.core.network.TokenManager
import com.tunnelwand.core.network.api.FavoritesApi
import com.tunnelwand.core.network.api.FileApi
import com.tunnelwand.core.network.api.HistoryApi
import com.tunnelwand.core.network.dto.FavoriteDto
import com.tunnelwand.core.network.dto.HistoryEntryDto
import com.tunnelwand.core.network.dto.PlaybackProgressRequest
import com.tunnelwand.core.network.safeApiCall
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

@Singleton
class VideoRepositoryAdapter @Inject constructor(
    private val fileApi: FileApi,
    private val historyApi: HistoryApi,
    private val favoritesApi: FavoritesApi,
    private val watchHistoryDao: WatchHistoryDao,
    private val baseUrlProvider: BaseUrlProvider,
    private val serverDao: ServerDao,
    private val tokenManager: TokenManager,
) : VideoRepository {

    override suspend fun getVideoInfo(videoId: String): Result<Video> {
        return safeApiCall {
            ensureActiveServer()
            val response = fileApi.getVideoById(videoId)
            Video(
                path = response.path,
                name = response.name,
                duration = response.duration,
                resolution = response.resolution,
                codec = response.codec,
                size = response.size,
                subtitles = response.subtitles.map { sub ->
                    Subtitle(
                        index = sub.index,
                        language = sub.language,
                        label = sub.label,
                        isDefault = sub.isDefault,
                        isForced = sub.isForced,
                    )
                },
                chapters = response.chapters.map { ch ->
                    Chapter(
                        title = ch.title,
                        startTime = ch.startTime,
                        endTime = ch.endTime,
                        thumbnailUrl = ch.thumbnailUrl,
                    )
                },
            )
        }
    }

    override suspend fun getVideoList(): Result<List<Video>> {
        return safeApiCall {
            ensureActiveServer()
            val response = fileApi.listVideos()
            response.videos.map { dto ->
                Video(
                    path = dto.path,
                    name = dto.name,
                    duration = dto.duration,
                    resolution = dto.resolution,
                    codec = dto.codec,
                    size = dto.size,
                )
            }
        }
    }

    override suspend fun getFavorites(): Result<List<Video>> {
        return safeApiCall {
            ensureActiveServer()
            favoritesApi.listFavorites().map { it.toVideo() }
        }
    }

    override suspend fun isFavorite(videoPath: String): Result<Boolean> {
        return safeApiCall {
            ensureActiveServer()
            favoritesApi.checkFavorite(videoPath).isFavorited
        }
    }

    override suspend fun setFavorite(videoPath: String, isFavorite: Boolean): Result<Boolean> {
        return safeApiCall {
            ensureActiveServer()
            val response = if (isFavorite) {
                favoritesApi.addFavorite(videoPath)
            } else {
                favoritesApi.removeFavorite(videoPath)
            }
            response.isFavorited
        }
    }

    override fun getWatchHistory(): Flow<List<WatchHistoryItem>> {
        return flow {
            when (val result = safeApiCall {
                ensureActiveServer()
                historyApi.getRecentHistory()
            }) {
                is Result.Success -> emit(result.data.map { it.toItem() })
                else -> emitAll(localWatchHistory())
            }
        }
    }

    override fun getContinueWatching(): Flow<List<WatchHistoryItem>> {
        return flow {
            when (val result = safeApiCall {
                ensureActiveServer()
                historyApi.getContinueWatching()
            }) {
                is Result.Success -> emit(result.data.map { it.toItem() })
                else -> emitAll(
                    watchHistoryDao.getContinueWatching().map { entities ->
                        entities.map { it.toItem() }
                    }
                )
            }
        }
    }

    override suspend fun deleteWatchHistoryEntry(historyId: String): Result<Unit> {
        historyId.toLongOrNull()?.let { id ->
            writeLocally("delete a history entry") { watchHistoryDao.deleteById(id) }
        }
        return safeApiCall {
            ensureActiveServer()
            historyApi.deleteHistoryEntry(historyId)
        }
    }

    override suspend fun getServerProgress(videoPath: String): SavedProgress? {
        val result = safeApiCall {
            ensureActiveServer()
            historyApi.getProgressByPath(videoPath).entry
        }
        return (result as? Result.Success)?.data?.let {
            SavedProgress(it.position, it.duration, it.isCompleted, it.lastWatched)
        }
    }

    override suspend fun getLocalProgress(videoPath: String): SavedProgress? {
        return watchHistoryDao.getByVideoPath(videoPath)?.let {
            SavedProgress(it.position, it.duration, it.isCompleted, it.lastWatched)
        }
    }

    override suspend fun updatePlaybackProgress(
        videoPath: String,
        position: Long,
        duration: Long,
        isCompleted: Boolean,
    ) {
        // A full or damaged disk must not stop the desktop from getting the position.
        writeLocally("save playback progress") {
            val existing = watchHistoryDao.getByVideoPath(videoPath)
            if (existing != null) {
                watchHistoryDao.updateProgress(videoPath, position, duration, isCompleted)
            } else {
                watchHistoryDao.insert(
                    WatchHistoryEntity(
                        videoPath = videoPath,
                        videoName = SharedPath.name(videoPath),
                        position = position,
                        duration = duration,
                        isCompleted = isCompleted,
                    )
                )
            }
        }

        safeApiCall {
            ensureActiveServer()
            historyApi.updateVideoProgress(
                videoPath = videoPath,
                request = PlaybackProgressRequest(
                    position = position,
                    duration = duration,
                    isCompleted = isCompleted,
                ),
            )
        }
    }

    override suspend fun getStreamUrl(videoPath: String): String {
        ensureActiveServer()
        val base = baseUrlProvider.getBaseUrl().trimEnd('/')
        return "$base/api/v1/video/${videoPath.encodePathPreservingSlashes()}"
    }

    /** Playback carries on without the local history; callers save as they leave. */
    private suspend fun writeLocally(what: String, write: suspend () -> Unit) {
        runCatchingCancellable { write() }.onFailure { Timber.w(it, "Could not %s", what) }
    }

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

    private fun String.encodePathPreservingSlashes(): String {
        return split('/').joinToString("/") { segment ->
            URLEncoder.encode(segment, StandardCharsets.UTF_8.toString()).replace("+", "%20")
        }
    }

    private fun WatchHistoryEntity.toItem(): WatchHistoryItem = WatchHistoryItem(
        id = id.toString(),
        videoPath = videoPath,
        videoName = videoName,
        position = position,
        duration = duration,
        lastWatched = lastWatched,
        isCompleted = isCompleted,
    )

    private fun HistoryEntryDto.toItem(): WatchHistoryItem = WatchHistoryItem(
        id = id,
        videoPath = videoPath.ifBlank { videoId },
        videoName = videoName.ifBlank { SharedPath.name(videoPath) },
        position = position,
        duration = duration,
        lastWatched = lastWatched,
        isCompleted = isCompleted,
        thumbnailUrl = thumbnailUrl.toThumbnailUrl(),
    )

    private fun FavoriteDto.toVideo(): Video = Video(
        path = videoPath.ifBlank { videoId },
        name = videoName.ifBlank { SharedPath.name(videoPath) },
        duration = duration,
        size = size,
        thumbnailUrl = thumbnailUrl.toThumbnailUrl(),
    )

    private fun String?.toThumbnailUrl(): String? {
        val value = this?.trim().orEmpty()
        if (value.isBlank()) return null
        if (value.startsWith("http://") || value.startsWith("https://")) return value
        val encodedPath = URLEncoder.encode(value, StandardCharsets.UTF_8.toString()).replace("+", "%20")
        return "${baseUrlProvider.getBaseUrl().trimEnd('/')}/api/v1/thumbnail?path=$encodedPath"
    }

    private fun localWatchHistory(): Flow<List<WatchHistoryItem>> {
        return watchHistoryDao.getRecentHistory().map { entities ->
            entities.map { it.toItem() }
        }
    }
}
