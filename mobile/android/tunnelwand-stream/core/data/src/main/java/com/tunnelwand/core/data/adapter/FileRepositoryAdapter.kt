package com.tunnelwand.core.data.adapter

import com.tunnelwand.core.domain.rule.SharedPath
import timber.log.Timber
import com.tunnelwand.core.common.runCatchingCancellable
import com.tunnelwand.core.common.Result
import com.tunnelwand.core.database.dao.SearchHistoryDao
import com.tunnelwand.core.database.dao.ServerDao
import com.tunnelwand.core.database.entity.SearchHistoryEntity
import com.tunnelwand.core.domain.port.FileRepository
import com.tunnelwand.core.model.FileEntry
import com.tunnelwand.core.network.BaseUrlProvider
import com.tunnelwand.core.network.TokenManager
import com.tunnelwand.core.network.api.FileApi
import com.tunnelwand.core.network.api.HistoryApi
import com.tunnelwand.core.network.dto.FileEntryDto
import com.tunnelwand.core.network.dto.HistoryEntryDto
import com.tunnelwand.core.network.dto.VideoDto
import com.tunnelwand.core.network.safeApiCall
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class FileRepositoryAdapter @Inject constructor(
    private val fileApi: FileApi,
    private val historyApi: HistoryApi,
    private val searchHistoryDao: SearchHistoryDao,
    private val serverDao: ServerDao,
    private val baseUrlProvider: BaseUrlProvider,
    private val tokenManager: TokenManager,
) : FileRepository {

    override suspend fun browseFolder(path: String): Result<List<FileEntry>> {
        return safeApiCall {
            ensureActiveServer()
            val response = fileApi.browse(path.trim().takeIf { it.isNotBlank() })
            response.entries.map { it.toDomain() }
        }
    }

    override suspend fun listLibraryVideos(): Result<List<FileEntry>> {
        return safeApiCall {
            ensureActiveServer()
            val entries = fileApi.listVideos().videos.map { it.toLibraryDomain() }
            val progressByPath = resumeProgressByPath()
            if (progressByPath.isEmpty()) {
                entries
            } else {
                entries.map { entry -> progressByPath[entry.path]?.let { entry.mergeResumeProgress(it) } ?: entry }
            }
        }
    }

    /**
     * Best-effort resume-progress lookup from watch history, keyed by
     * absolute file path. Failures collapse to "no progress known" rather
     * than failing the whole library load — a missing progress overlay is
     * far less disruptive than an empty Library tab.
     */
    private suspend fun resumeProgressByPath(): Map<String, HistoryEntryDto> {
        return runCatchingCancellable { historyApi.listHistory().entries }
            .getOrDefault(emptyList())
            .filter { it.videoPath.isNotBlank() }
            .associateBy { it.videoPath }
    }

    private fun FileEntry.mergeResumeProgress(entry: HistoryEntryDto): FileEntry = copy(
        resumePositionMs = entry.position,
        isWatchCompleted = entry.isCompleted,
        durationMs = durationMs?.takeIf { it > 0L } ?: entry.duration.takeIf { it > 0L },
    )

    override suspend fun searchVideos(query: String): Result<List<FileEntry>> {
        return safeApiCall {
            ensureActiveServer()
            val response = fileApi.searchVideos(query)
            response.videos.map { it.toDomain() }
        }
    }

    override suspend fun saveSearchQuery(query: String) {
        // Losing a recent search is fine; failing the search over it is not.
        runCatchingCancellable {
            searchHistoryDao.insert(SearchHistoryEntity(query = query))
            searchHistoryDao.trimToSize(50)
        }.onFailure { Timber.w(it, "Could not save the search") }
    }

    override fun getRecentSearches(): Flow<List<String>> {
        return searchHistoryDao.getRecentSearches().map { entities ->
            entities.map { it.query }
        }
    }

    override suspend fun clearSearchHistory() {
        searchHistoryDao.clearAll()
    }

    private suspend fun ensureActiveServer() {
        val activeServer = serverDao.getActiveServer()
            ?: throw IllegalStateException("No paired desktop server found. Pair with the desktop app first.")
        baseUrlProvider.setActiveServer(activeServer.host, activeServer.port, activeServer.certSha256)
        activeServer.authToken
            ?.takeIf { it.isNotBlank() }
            ?.let { tokenManager.setToken(it) }
            ?: tokenManager.clearToken()
    }

    private fun FileEntryDto.toDomain(): FileEntry {
        val resolvedName = name.ifBlank { SharedPath.name(path) }
        val resolvedExtension = extension.ifBlank {
            resolvedName.substringAfterLast('.', missingDelimiterValue = "")
        }
        return FileEntry(
            name = resolvedName,
            path = path,
            isDirectory = isDir,
            size = size,
            modifiedAt = modified,
            extension = resolvedExtension,
            mimeType = mimeType,
        )
    }

    // `/api/v1/videos/search` returns files only (never directories), so this
    // mirrors FileEntryDto.toDomain() minus the fields VideoDto doesn't carry
    // (mime type, modified time) — extension is derived from the filename,
    // same fallback FileEntryDto uses when the server omits it.
    private fun VideoDto.toDomain(): FileEntry {
        val resolvedName = name.ifBlank { SharedPath.name(path) }
        val resolvedExtension = resolvedName.substringAfterLast('.', missingDelimiterValue = "")
        return FileEntry(
            name = resolvedName,
            path = path,
            isDirectory = false,
            size = size,
            modifiedAt = 0L,
            extension = resolvedExtension,
            mimeType = "",
        )
    }

    // `/api/v1/videos` (the indexed library) carries real metadata
    // `/api/v1/videos/search` never does: thumbnail, media type and duration.
    private fun VideoDto.toLibraryDomain(): FileEntry {
        val resolvedName = name.ifBlank { SharedPath.name(path) }
        val resolvedExtension = resolvedName.substringAfterLast('.', missingDelimiterValue = "")
        return FileEntry(
            name = resolvedName,
            path = path,
            isDirectory = false,
            size = size,
            modifiedAt = modifiedAt.toEpochMillisOrZero(),
            extension = resolvedExtension,
            mimeType = mimeType.orEmpty(),
            thumbnailUrl = thumbnailUrl.toThumbnailUrl(),
            durationMs = durationSecs?.takeIf { it > 0.0 }?.let { (it * 1000).toLong() },
            isIndexed = true,
        )
    }

    // The desktop formats `modified_at` as "yyyy-MM-dd HH:mm" (see
    // `ensure_video_id` in the desktop's media_lookup.rs) rather than an
    // epoch or ISO-8601 timestamp — parse it best-effort for date sorting,
    // falling back to 0 (sorts last) rather than failing the whole entry.
    private fun String?.toEpochMillisOrZero(): Long {
        val value = this?.trim().orEmpty()
        if (value.isBlank()) return 0L
        return runCatching {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).parse(value)?.time
        }.getOrNull() ?: 0L
    }

    // Same convention VideoRepositoryAdapter.toThumbnailUrl() uses for History/
    // Favorites thumbnails: the server hands back a raw filesystem path
    // (`thumbnail_path`), which only resolves through the authenticated
    // `/api/v1/thumbnail?path=` route, never directly.
    private fun String?.toThumbnailUrl(): String? {
        val value = this?.trim().orEmpty()
        if (value.isBlank()) return null
        if (value.startsWith("http://") || value.startsWith("https://")) return value
        val encodedPath = URLEncoder.encode(value, StandardCharsets.UTF_8.toString()).replace("+", "%20")
        return "${baseUrlProvider.getBaseUrl().trimEnd('/')}/api/v1/thumbnail?path=$encodedPath"
    }
}
