package com.tunnelwand.core.data.download

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.yield
import kotlinx.coroutines.flow.MutableStateFlow
import com.tunnelwand.core.common.Result
import com.tunnelwand.core.database.entity.DownloadEntity
import com.tunnelwand.core.model.LocalDownload
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class TransfersTest {

    private val content = ByteArray(DEFAULT_BUFFER_SIZE * 3) { it.toByte() }

    private fun row(id: String, status: String) =
        DownloadEntity(id = id, videoPath = id, fileName = id, status = status)

    @Test
    fun `copies everything and reports the count`() = runBlocking {
        val output = ByteArrayOutputStream()

        val copied = ByteArrayInputStream(content).copyCancellableTo(output) {}

        assertEquals(content.size.toLong(), copied)
        assertArrayEquals(content, output.toByteArray())
    }

    @Test
    fun `cancellation stops the copy`() = runBlocking {
        val output = ByteArrayOutputStream()

        val job: Job = launch {
            ByteArrayInputStream(content).copyCancellableTo(output) { currentCoroutineContext().cancel() }
        }
        job.join()

        assertTrue(job.isCancelled)
        assertEquals(DEFAULT_BUFFER_SIZE, output.size())
    }

    @Test
    fun `a dropped connection is reported to the caller`() {
        val broken = object : InputStream() {
            override fun read(): Int = throw IOException("reset")
        }

        assertThrows(IOException::class.java) {
            runBlocking { broken.copyCancellableTo(ByteArrayOutputStream()) {} }
        }
    }

    @Test
    fun `rows left unfinished by an earlier process become failed`() = runBlocking {
        val dao = FakeDownloadDao(
            row("pending", LocalDownload.STATUS_PENDING),
            row("half", LocalDownload.STATUS_DOWNLOADING),
            row("running", LocalDownload.STATUS_DOWNLOADING),
            row("done", LocalDownload.STATUS_COMPLETED),
        )

        dao.failInterrupted(isRunning = { it == "running" })

        assertEquals(LocalDownload.STATUS_FAILED, dao.rows.getValue("pending").status)
        assertEquals(LocalDownload.STATUS_FAILED, dao.rows.getValue("half").status)
        assertEquals(LocalDownload.STATUS_DOWNLOADING, dao.rows.getValue("running").status)
        assertEquals(LocalDownload.STATUS_COMPLETED, dao.rows.getValue("done").status)
    }

    @Test
    fun `clearing keeps the rows whose file could not be deleted`() = runBlocking {
        val dao = FakeDownloadDao(
            row("locked", LocalDownload.STATUS_COMPLETED),
            row("free", LocalDownload.STATUS_COMPLETED),
        )

        val result = dao.clearDeletable { row ->
            if (row.id == "locked") Result.Error(IOException("locked")) else Result.Success(Unit)
        }

        assertTrue(result is Result.Error)
        assertEquals(setOf("locked"), dao.rows.keys)
    }

    @Test
    fun `only the allowed number of transfers run at once`() = runBlocking {
        val limit = MutableStateFlow(2)
        val slots = TransferSlots(limit)
        var running = 0
        var peak = 0
        val finish = CompletableDeferred<Unit>()

        val jobs = List(5) {
            launch {
                slots.withSlot {
                    peak = maxOf(peak, ++running)
                    finish.await()
                    running--
                }
            }
        }
        repeat(20) { yield() }
        assertEquals(2, running)

        limit.value = 3
        repeat(20) { yield() }
        assertEquals(3, running)

        finish.complete(Unit)
        jobs.joinAll()
        assertEquals(3, peak)
    }

    @Test
    fun `cancelling aborts a blocked read`() = runBlocking {
        val unblocked = CountDownLatch(1)
        val started = CompletableDeferred<Unit>()
        var released = false

        val job = launch(Dispatchers.IO) {
            abortingOnCancel(abort = unblocked::countDown) {
                started.complete(Unit)
                released = unblocked.await(5, TimeUnit.SECONDS)
            }
        }
        started.await()
        job.cancelAndJoin()

        assertTrue(released)
    }

    @Test
    fun `a transfer that finishes is not aborted`() = runBlocking {
        var aborted = false

        abortingOnCancel(abort = { aborted = true }) {}

        assertEquals(false, aborted)
    }
}
