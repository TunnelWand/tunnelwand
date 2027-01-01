package com.tunnelwand.core.data.download

import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Response
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import com.tunnelwand.core.common.Result
import com.tunnelwand.core.database.dao.DownloadDao
import com.tunnelwand.core.database.entity.DownloadEntity
import com.tunnelwand.core.datastore.PreferencesManager
import com.tunnelwand.core.domain.port.VideoRepository
import com.tunnelwand.core.model.DownloadEnqueueResult
import com.tunnelwand.core.model.LocalDownload
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber

/**
 * Downloads library videos onto the device for offline playback, streaming the
 * desktop's `api/v1/video/{path}` endpoint to a file and tracking lifecycle in
 * the Room `downloads` table.
 *
 * Each download is keyed by its library [videoPath] so re-requesting the same
 * file is a no-op while it's pending/active/complete. Work runs on an
 * application-scoped supervisor so it survives screen navigation (but not, by
 * design, full process death — re-enqueue handles that on next launch).
 */
@Singleton
class OfflineDownloadManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val videoRepository: VideoRepository,
    private val downloadDao: DownloadDao,
    private val okHttpClient: OkHttpClient,
    private val preferencesManager: PreferencesManager,
) {
    // A failed database or file operation must not take the app down.
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO +
            CoroutineExceptionHandler { _, e -> Timber.e(e, "Offline download bookkeeping failed") },
    )
    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val slots = TransferSlots(preferencesManager.simultaneousDownloads)

    /**
     * Held while a stopped download's file is removed, so a retry or re-enqueue
     * cannot start writing the same file in the middle of the clean-up.
     */
    private val cleanup = Mutex()

    /** Settles rows left over from an earlier process before new work starts. */
    private val recovery: Job = scope.launch {
        downloadDao.failInterrupted(isRunning = activeJobs::containsKey)
    }

    /** Canonical on-device downloads directory (matches Storage's accounting). */
    fun downloadsDir(): File = downloadsDirectory(context)

    /**
     * Start (or resume) an offline download. Returns the [DownloadEnqueueResult] so the
     * caller can surface "started" vs "already downloading/downloaded".
     */
    suspend fun enqueue(videoPath: String, fileName: String): DownloadEnqueueResult {
        recovery.join()
        cleanup.withLock {}
        val id = videoPath
        val existing = downloadDao.getDownloadById(id)
        if (existing != null) {
            when (existing.status) {
                LocalDownload.STATUS_COMPLETED -> return DownloadEnqueueResult.AlreadyDownloaded
                LocalDownload.STATUS_PENDING, LocalDownload.STATUS_DOWNLOADING ->
                    if (activeJobs.containsKey(id)) return DownloadEnqueueResult.AlreadyDownloading
                // FAILED (or stale active) falls through to a fresh attempt.
            }
        }
        downloadDao.insert(
            DownloadEntity(
                id = id,
                videoPath = videoPath,
                fileName = fileName,
                status = LocalDownload.STATUS_PENDING,
                progress = 0f,
                downloadedSize = 0L,
            ),
        )
        start(id, videoPath, fileName)
        return DownloadEnqueueResult.Started
    }

    /**
     * A ready-to-play URI string for a COMPLETED download of [videoPath], or null.
     * Internal downloads return a `file://` URI; downloads written to a chosen SAF
     * folder return the `content://` document URI as-is.
     */
    suspend fun completedPlayableUri(videoPath: String): String? {
        val row = downloadDao.getDownloadById(videoPath) ?: return null
        if (row.status != LocalDownload.STATUS_COMPLETED) return null
        val path = row.localPath.takeIf { it.isNotBlank() } ?: return null
        return when {
            path.startsWith("content://") ->
                path.takeIf { DocumentFile.fromSingleUri(context, Uri.parse(it))?.exists() == true }
            else -> File(path).takeIf { it.exists() }?.let { Uri.fromFile(it).toString() }
        }
    }

    /** Re-attempt a previously failed download. */
    suspend fun retry(id: String) {
        recovery.join()
        cleanup.withLock {}
        val row = downloadDao.getDownloadById(id) ?: return
        if (activeJobs.containsKey(id)) return
        downloadDao.updateStatus(id, LocalDownload.STATUS_PENDING)
        start(id, row.videoPath, row.fileName)
    }

    /** Cancel an in-flight download and mark it failed; keeps the row for retry. */
    fun cancel(id: String) {
        val job = activeJobs.remove(id)
        job?.cancel()
        // Undispatched, so the lock is taken before a following retry can ask for it.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            cleanup.withLock {
                // The transfer may still be writing; delete only once it stops.
                job?.join()
                deleteArtifactFor(id)
                downloadDao.updateStatus(id, LocalDownload.STATUS_FAILED)
            }
        }
    }

    /**
     * Remove a download entirely: cancel if active, delete the file, then the row.
     *
     * If the on-disk artifact can't be removed (permission denied, I/O error, file
     * locked, etc.) the DB row is deliberately kept so the download stays visible
     * and retryable — otherwise the file would become an untracked orphan. A file
     * that's already gone is treated as a successful delete.
     */
    suspend fun delete(id: String): Result<Unit> {
        activeJobs.remove(id)?.cancelAndJoin()
        val artifactResult = deleteArtifactFor(id)
        if (artifactResult is Result.Error) {
            Timber.w(artifactResult.exception, "Failed to delete artifact for %s; keeping DB row", id)
            return artifactResult
        }
        downloadDao.deleteById(id)
        return Result.Success(Unit)
    }

    /** Clear every download (used by Storage → Clear Downloads). */
    suspend fun clearAll(): Result<Unit> {
        val running = activeJobs.values.toList()
        activeJobs.clear()
        running.forEach { it.cancel() }
        running.joinAll()
        val result = downloadDao.clearDeletable(::deleteArtifact)
        // Leftover partial files in the internal folder that no row points at.
        if (result is Result.Success) downloadsDir().listFiles()?.forEach { it.delete() }
        return result
    }

    private fun start(id: String, videoPath: String, fileName: String) {
        // Lazy, so the job is registered before it can finish and remove itself.
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                slots.withSlot {
                    downloadDao.updateStatus(id, LocalDownload.STATUS_DOWNLOADING)
                    val url = videoRepository.getStreamUrl(videoPath)
                    val name = safeName(id, fileName)
                    // Honor the user-chosen SAF folder when set & writable; else internal dir.
                    val tree = currentTreeDir()
                    val localPath: String = if (tree != null) {
                        tree.findFile(name)?.delete()
                        val doc = tree.createFile(mimeTypeFor(name), name)
                            ?: throw IllegalStateException("Couldn't create file in the chosen folder")
                        // Persist the target URI early so cancel/delete can clean up a partial.
                        downloadDao.getDownloadById(id)?.let { row ->
                            downloadDao.update(row.copy(localPath = doc.uri.toString()))
                        }
                        downloadStream(url, id) {
                            context.contentResolver.openOutputStream(doc.uri)
                                ?: throw IllegalStateException("Couldn't open the chosen folder for writing")
                        }
                        doc.uri.toString()
                    } else {
                        val dest = File(downloadsDir().apply { mkdirs() }, name)
                        downloadDao.getDownloadById(id)?.let { row ->
                            downloadDao.update(row.copy(localPath = dest.absolutePath))
                        }
                        downloadStream(url, id) { dest.outputStream() }
                        dest.absolutePath
                    }
                    downloadDao.update(
                        downloadDao.getDownloadById(id)?.copy(
                            status = LocalDownload.STATUS_COMPLETED,
                            progress = 1f,
                            localPath = localPath,
                        ) ?: return@withSlot,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A cancelled job can still fail later (a read timing out). It
                // must not overwrite the state of a retry started meanwhile.
                currentCoroutineContext().ensureActive()
                Timber.w(e, "Offline download failed for %s", id)
                deleteArtifactFor(id)
                downloadDao.updateStatus(id, LocalDownload.STATUS_FAILED)
            } finally {
                activeJobs.remove(id, currentCoroutineContext().job)
            }
        }
        activeJobs[id] = job
        job.start()
    }

    /** The folder picker's provider records this type; only media used to be downloaded. */
    private fun mimeTypeFor(name: String): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
            ?: "application/octet-stream"

    /** DocumentFile for the user-chosen, writable download folder, or null for internal. */
    private suspend fun currentTreeDir(): DocumentFile? {
        val uriStr = preferencesManager.downloadLocationUri.first()?.takeIf { it.isNotBlank() } ?: return null
        return runCatching { DocumentFile.fromTreeUri(context, Uri.parse(uriStr)) }
            .getOrNull()
            ?.takeIf { it.isDirectory && it.canWrite() }
    }

    private suspend fun downloadStream(url: String, id: String, openOutput: () -> OutputStream) {
        val call = okHttpClient.newCall(Request.Builder().url(url).build())
        abortingOnCancel(call::cancel) { receive(call.execute(), id, openOutput) }
    }

    private suspend fun receive(response: Response, id: String, openOutput: () -> OutputStream) {
        response.use {
            if (!it.isSuccessful) throw IllegalStateException("HTTP ${it.code}")
            val body = it.body ?: throw IllegalStateException("Empty response body")
            val total = body.contentLength().takeIf { len -> len > 0 } ?: 0L
            if (total > 0) {
                downloadDao.getDownloadById(id)?.let { row -> downloadDao.update(row.copy(totalSize = total)) }
            }
            var lastReported = 0L
            val downloaded = body.byteStream().use { input ->
                openOutput().use { output ->
                    input.copyCancellableTo(output) { copied ->
                        // Throttle DB writes to ~every 512 KB to avoid hammering Room.
                        if (copied - lastReported >= PROGRESS_STEP_BYTES) {
                            lastReported = copied
                            val progress = if (total > 0) copied.toFloat() / total else 0f
                            downloadDao.updateProgress(id, progress, copied)
                        }
                    }
                }
            }
            downloadDao.updateProgress(id, 1f, downloaded)
        }
    }

    /** Delete the on-device artifact (internal file or SAF document) for [id]. */
    private suspend fun deleteArtifactFor(id: String): Result<Unit> {
        val row = downloadDao.getDownloadById(id) ?: return Result.Success(Unit)
        return deleteArtifact(row)
    }

    /**
     * Delete the on-device artifact for [row], distinguishing a file that's
     * already gone (fine, treated as success) from a genuine delete failure
     * (permission denied, I/O error, file locked) which is surfaced as
     * [Result.Error] instead of being swallowed.
     */
    private fun deleteArtifact(row: DownloadEntity): Result<Unit> {
        val path = row.localPath
        return when {
            path.startsWith("content://") -> deleteDocumentFile(path)
            path.isNotBlank() -> deleteFile(File(path))
            else -> deleteFile(File(downloadsDir(), safeName(row.id, row.fileName)))
        }
    }

    private fun deleteFile(file: File): Result<Unit> =
        runCatching { check(!file.exists() || file.delete()) { "Couldn't delete ${file.name}" } }
            .fold(
                onSuccess = { Result.Success(Unit) },
                onFailure = { e -> Result.Error(e, "Couldn't delete the downloaded file") },
            )

    private fun deleteDocumentFile(uriStr: String): Result<Unit> =
        runCatching {
            val doc = DocumentFile.fromSingleUri(context, Uri.parse(uriStr))
            check(doc == null || !doc.exists() || doc.delete()) { "Couldn't delete the downloaded file" }
        }.fold(
            onSuccess = { Result.Success(Unit) },
            onFailure = { e -> Result.Error(e, "Couldn't delete the downloaded file") },
        )

    /** Stable, filesystem-safe name; prefix with a hash of the id to avoid collisions. */
    private fun safeName(id: String, fileName: String): String {
        val cleaned = fileName.ifBlank { "video" }.replace(Regex("[^A-Za-z0-9._-]"), "_")
        // File systems cap a name at 255 bytes; the end is kept for its extension.
        return "${id.hashCode().toUInt()}_${cleaned.takeLast(MAX_NAME_CHARS)}"
    }

    private companion object {
        const val PROGRESS_STEP_BYTES = 512L * 1024
        const val MAX_NAME_CHARS = 200
    }
}

/** Pure mapping from the Room row to the offline-download domain model. */
internal fun DownloadEntity.toLocalDownload(): LocalDownload = LocalDownload(
    id = id,
    fileName = fileName,
    videoPath = videoPath,
    totalBytes = totalSize,
    downloadedBytes = downloadedSize,
    progress = progress,
    status = status,
    localPath = localPath,
)
