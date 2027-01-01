package com.tunnelwand.feature.downloads

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.model.DownloadEnqueueResult
import com.tunnelwand.core.domain.port.DownloadsRepository
import com.tunnelwand.core.model.LocalDownload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DownloadsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `maps statuses from repository flow`() = runTest {
        val repo = FakeDownloadsRepository(
            listOf(
                dl("1", "a.mp4", LocalDownload.STATUS_DOWNLOADING),
                dl("2", "b.mp4", LocalDownload.STATUS_COMPLETED),
                dl("3", "c.mp4", LocalDownload.STATUS_FAILED),
                dl("4", "d.mp4", LocalDownload.STATUS_PENDING),
            ),
        )
        val vm = DownloadsViewModel(repo)
        val job = backgroundScope.launch { vm.uiState.collect {} }
        advanceUntilIdle()

        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertEquals(4, state.downloads.size)
        assertEquals(DownloadStatus.DOWNLOADING, state.downloads[0].status)
        assertEquals(DownloadStatus.COMPLETED, state.downloads[1].status)
        assertEquals(DownloadStatus.FAILED, state.downloads[2].status)
        assertEquals(DownloadStatus.PENDING, state.downloads[3].status)
        job.cancel()
    }

    @Test
    fun `a database failure on retry is shown instead of crashing`() = runTest {
        val repo = FakeDownloadsRepository().apply { retryFailure = IllegalStateException("full") }
        val vm = DownloadsViewModel(repo)
        val job = backgroundScope.launch { vm.uiState.collect {} }

        vm.retryDownload("1")
        advanceUntilIdle()

        assertEquals("Couldn't restart the download", vm.uiState.value.errorMessage)
        job.cancel()
    }

    @Test
    fun `setFilter narrows filteredDownloads`() = runTest {
        val repo = FakeDownloadsRepository(
            listOf(
                dl("1", "a.mp4", LocalDownload.STATUS_DOWNLOADING),
                dl("2", "b.mp4", LocalDownload.STATUS_COMPLETED),
            ),
        )
        val vm = DownloadsViewModel(repo)
        val job = backgroundScope.launch { vm.uiState.collect {} }
        advanceUntilIdle()

        vm.setFilter(DownloadFilter.COMPLETED)
        advanceUntilIdle()
        assertEquals(DownloadFilter.COMPLETED, vm.uiState.value.filter)
        assertEquals(1, vm.filteredDownloads.size)
        assertEquals("b.mp4", vm.filteredDownloads.first().filename)
        job.cancel()
    }

    @Test
    fun `deleteDownload removes the row via repository`() = runTest {
        val repo = FakeDownloadsRepository(listOf(dl("7", "x.mp4", LocalDownload.STATUS_COMPLETED)))
        val vm = DownloadsViewModel(repo)
        val job = backgroundScope.launch { vm.uiState.collect {} }
        advanceUntilIdle()

        vm.deleteDownload("7")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.downloads.isEmpty())
        job.cancel()
    }

    @Test
    fun `deleteDownload surfaces an error and keeps the row when the artifact delete fails`() = runTest {
        val repo = FakeDownloadsRepository(listOf(dl("7", "x.mp4", LocalDownload.STATUS_COMPLETED)))
        repo.failDeleteFor("7", "Couldn't delete the downloaded file")
        val vm = DownloadsViewModel(repo)
        val job = backgroundScope.launch { vm.uiState.collect {} }
        advanceUntilIdle()

        vm.deleteDownload("7")
        advanceUntilIdle()

        // Row stays visible/retryable — no silent orphan, and the failure is surfaced.
        assertEquals(1, vm.uiState.value.downloads.size)
        assertEquals("Couldn't delete the downloaded file", vm.uiState.value.errorMessage)

        vm.dismissError()
        advanceUntilIdle()
        assertEquals(null, vm.uiState.value.errorMessage)
        job.cancel()
    }

    @Test
    fun `retryDownload forwards to repository and reflects new status`() = runTest {
        val repo = FakeDownloadsRepository(listOf(dl("1", "x.mp4", LocalDownload.STATUS_FAILED)))
        val vm = DownloadsViewModel(repo)
        val job = backgroundScope.launch { vm.uiState.collect {} }
        advanceUntilIdle()

        vm.retryDownload("1")
        advanceUntilIdle()
        assertEquals(listOf("1"), repo.retried)
        assertEquals(DownloadStatus.DOWNLOADING, vm.uiState.value.downloads.first().status)
        job.cancel()
    }

    private fun dl(id: String, name: String, status: String): LocalDownload = LocalDownload(
        id = id,
        fileName = name,
        videoPath = "/library/$name",
        totalBytes = 1000,
        downloadedBytes = 500,
        progress = 0.5f,
        status = status,
        localPath = "",
    )
}

private class FakeDownloadsRepository(
    initial: List<LocalDownload> = emptyList(),
) : DownloadsRepository {
    private val state = MutableStateFlow(initial)
    val retried = mutableListOf<String>()
    private val failingDeletes = mutableMapOf<String, String>()

    /** Simulates an on-disk artifact delete failure for [id] (row is kept). */
    fun failDeleteFor(id: String, message: String) {
        failingDeletes[id] = message
    }

    override fun observeDownloads(): Flow<List<LocalDownload>> = state

    override suspend fun enqueue(videoPath: String, fileName: String): DownloadEnqueueResult =
        DownloadEnqueueResult.Started

    var retryFailure: Exception? = null

    override suspend fun retry(id: String) {
        retryFailure?.let { throw it }
        retried += id
        state.update { list -> list.map { if (it.id == id) it.copy(status = LocalDownload.STATUS_DOWNLOADING) else it } }
    }

    override fun cancel(id: String) = Unit

    override suspend fun delete(id: String): Result<Unit> {
        val failureMessage = failingDeletes[id]
        if (failureMessage != null) {
            return Result.Error(IllegalStateException(failureMessage), failureMessage)
        }
        state.update { list -> list.filterNot { it.id == id } }
        return Result.Success(Unit)
    }

    override suspend fun clearAll(): Result<Unit> {
        state.value = emptyList()
        return Result.Success(Unit)
    }

    override suspend fun completedLocalPath(videoPath: String): String? =
        state.value.firstOrNull { it.id == videoPath && it.status == LocalDownload.STATUS_COMPLETED }
            ?.localPath
            ?.takeIf { it.isNotBlank() }
}
