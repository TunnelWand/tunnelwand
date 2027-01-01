package com.tunnelwand.core.data.download

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import com.tunnelwand.core.common.Result
import com.tunnelwand.core.database.entity.DownloadEntity
import com.tunnelwand.core.database.dao.DownloadDao
import com.tunnelwand.core.model.LocalDownload
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first

/**
 * Copies until the end of the stream and returns the byte count. Stops with a
 * CancellationException as soon as the calling coroutine is cancelled.
 */
internal suspend fun InputStream.copyCancellableTo(
    output: OutputStream,
    onProgress: suspend (copied: Long) -> Unit,
): Long {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var copied = 0L
    while (true) {
        currentCoroutineContext().ensureActive()
        val read = read(buffer)
        if (read == -1) return copied
        output.write(buffer, 0, read)
        copied += read
        onProgress(copied)
    }
}

/**
 * Downloads run in this process only, so an unfinished row without a running
 * job was cut off (process death, reboot). Marking it failed offers a retry
 * instead of a progress bar that never moves.
 */
internal suspend fun DownloadDao.failInterrupted(isRunning: (id: String) -> Boolean) {
    getAllDownloads().first()
        .filter {
            it.status == LocalDownload.STATUS_PENDING ||
                it.status == LocalDownload.STATUS_DOWNLOADING
        }
        .filterNot { isRunning(it.id) }
        .forEach { updateStatus(it.id, LocalDownload.STATUS_FAILED) }
}

/**
 * Removes every download whose file can be deleted. A row whose file is still
 * there is kept, so it stays visible instead of becoming an untracked orphan.
 * Returns the first failure.
 */
internal suspend fun DownloadDao.clearDeletable(
    deleteArtifact: (DownloadEntity) -> Result<Unit>,
): Result<Unit> {
    var failure: Result<Unit> = Result.Success(Unit)
    for (row in getAllDownloads().first()) {
        when (val deleted = deleteArtifact(row)) {
            is Result.Error -> failure = deleted
            else -> deleteById(row.id)
        }
    }
    return failure
}

/** Lets at most `limit` transfers run at once; the rest wait their turn. */
internal class TransferSlots(private val limit: Flow<Int>) {
    private val busy = MutableStateFlow(0)

    suspend fun <T> withSlot(block: suspend () -> T): T {
        while (true) {
            // Suspends until both the setting and the count leave room.
            val seen = combine(busy, limit) { running, max -> running to max.coerceAtLeast(1) }
                .first { (running, max) -> running < max }
                .first
            if (busy.compareAndSet(seen, seen + 1)) break
        }
        try {
            return block()
        } finally {
            busy.update { it - 1 }
        }
    }
}

/**
 * Runs [block], calling [abort] as soon as the coroutine is cancelled. Blocking
 * I/O ignores cancellation; [abort] is what unblocks it.
 */
internal suspend fun <T> abortingOnCancel(abort: () -> Unit, block: suspend () -> T): T =
    coroutineScope {
        var finished = false
        // Started at once: a coroutine cancelled before its first dispatch never runs its finally.
        val watcher = launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                if (!finished) abort()
            }
        }
        try {
            block().also { finished = true }
        } finally {
            watcher.cancel()
        }
    }
