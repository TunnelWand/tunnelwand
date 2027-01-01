package com.tunnelwand.feature.files

import androidx.lifecycle.SavedStateHandle
import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.DownloadsRepository
import com.tunnelwand.core.domain.port.FileRepository
import com.tunnelwand.core.domain.port.ServerRepository
import com.tunnelwand.core.model.FileEntry
import java.io.IOException
import org.junit.Assert.assertTrue
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import com.tunnelwand.core.model.LocalDownload
import com.tunnelwand.core.model.DownloadEnqueueResult
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FilesViewModelTest {

    @Before fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private class Files : FileRepository {
        val searches = mutableMapOf<String, CompletableDeferred<Result<List<FileEntry>>>>()
        fun answer(query: String) = searches.getOrPut(query) { CompletableDeferred() }

        override suspend fun searchVideos(query: String) = answer(query).await()
        override suspend fun saveSearchQuery(query: String) = Unit
        override fun getRecentSearches() = flowOf(emptyList<String>())
        override suspend fun listLibraryVideos(): Result<List<FileEntry>> = Result.Success(emptyList())
        val folders = mutableMapOf<String, List<FileEntry>>()
        override suspend fun browseFolder(path: String): Result<List<FileEntry>> =
            Result.Success(folders[path].orEmpty())
        override suspend fun clearSearchHistory() = Unit
    }

    private inline fun <reified T> unused(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
            if (method.name == "observeActiveServer") flowOf(null) else error(method.name)
        } as T

    /** One row per video path, as the real table holds them. */
    private class Downloads : DownloadsRepository {
        val rows = MutableStateFlow<List<LocalDownload>>(emptyList())
        val enqueued = mutableListOf<String>()
        val deleted = mutableListOf<String>()
        var location: String? = "file:///downloads/1_report.pdf"

        fun put(path: String, status: String, progress: Float = 0f, totalBytes: Long = 0L) {
            rows.value = rows.value.filterNot { it.videoPath == path } +
                LocalDownload(path, path.substringAfterLast('/'), path, totalBytes, 0L, progress, status, "")
        }

        override fun observeDownloads() = rows
        override suspend fun enqueue(videoPath: String, fileName: String): DownloadEnqueueResult {
            if (rows.value.any { it.videoPath == videoPath && it.status == LocalDownload.STATUS_COMPLETED }) {
                return DownloadEnqueueResult.AlreadyDownloaded
            }
            enqueued += videoPath
            put(videoPath, LocalDownload.STATUS_PENDING)
            return DownloadEnqueueResult.Started
        }
        override suspend fun delete(id: String): Result<Unit> {
            deleted += id
            rows.value = rows.value.filterNot { it.id == id }
            return Result.Success(Unit)
        }
        override suspend fun completedLocalPath(videoPath: String) = location
        override suspend fun retry(id: String) = error("retry")
        override fun cancel(id: String) = error("cancel")
        override suspend fun clearAll(): Result<Unit> = error("clearAll")
    }

    private val files = Files()
    private val downloads = Downloads()

    private fun viewModel(vararg args: Pair<String, Any>) = FilesViewModel(
        files,
        unused<ServerRepository>(),
        downloads,
        SavedStateHandle(args.toMap()),
    )

    private fun entry(name: String) = FileEntry(path = "/$name", name = name, isDirectory = false, extension = "mp4")

    @Test
    fun `showing all files lifts a media type filter that would hide them`() {
        val vm = viewModel()
        assertEquals(FilterType.Videos, vm.filterType.value)

        vm.setShowAllFiles(true)

        assertEquals(FilterType.All, vm.filterType.value)
    }

    @Test
    fun `a failed search says so instead of showing no results`() = runTest {
        val vm = viewModel()

        vm.search("cat")
        files.answer("cat").complete(Result.Error(IOException("offline"), "Network error: offline"))

        assertEquals("Network error: offline", vm.searchError.value)
        assertEquals(false, vm.isSearching.value)
    }

    @Test
    fun `a slow older search cannot overwrite the newer one`() = runTest {
        val vm = viewModel()

        vm.search("ca")
        vm.search("cat")
        files.answer("cat").complete(Result.Success(listOf(entry("cat.mp4"))))
        files.answer("ca").complete(Result.Success(listOf(entry("car.mp4"))))

        assertEquals(listOf("cat.mp4"), vm.searchResults.value.map { it.name })
        assertNull(vm.searchError.value)
    }

    private val document = FileEntry(
        path = "/home/alice/Docs/report.pdf",
        name = "report.pdf",
        isDirectory = false,
        size = 10,
        extension = "pdf",
    )

    @Test
    fun `tapping a document downloads it once and then offers it`() {
        val vm = viewModel()

        vm.openDocument(document)
        vm.openDocument(document)

        assertEquals(listOf(document.path), downloads.enqueued)
        assertEquals(DocumentOpen.Downloading("report.pdf", null), vm.documentOpen.value)

        downloads.put(document.path, LocalDownload.STATUS_DOWNLOADING, progress = 0.5f)
        assertEquals(DocumentOpen.Downloading("report.pdf", 0.5f), vm.documentOpen.value)

        downloads.put(document.path, LocalDownload.STATUS_COMPLETED, progress = 1f, totalBytes = 10)
        assertEquals(
            DocumentOpen.Ready(DownloadedDocument("report.pdf", "file:///downloads/1_report.pdf")),
            vm.documentOpen.value,
        )
    }

    @Test
    fun `a failed download reports it and can be tried again`() = runTest(UnconfinedTestDispatcher()) {
        val vm = viewModel()
        val messages = mutableListOf<String>()
        backgroundScope.launch { vm.messages.collect { messages += it } }

        vm.openDocument(document)
        downloads.put(document.path, LocalDownload.STATUS_FAILED)

        assertEquals(DocumentOpen.Idle, vm.documentOpen.value)
        assertEquals(listOf("Couldn't download \"report.pdf\""), messages)
        vm.openDocument(document)
        assertEquals(2, downloads.enqueued.size)
    }

    @Test
    fun `cancelling removes the partial download`() {
        val vm = viewModel()

        vm.openDocument(document)
        vm.cancelDocumentOpen()

        assertEquals(DocumentOpen.Idle, vm.documentOpen.value)
        assertEquals(listOf(document.path), downloads.deleted)
    }

    @Test
    fun `an up to date copy is opened without downloading again`() {
        downloads.put(document.path, LocalDownload.STATUS_COMPLETED, totalBytes = 10)
        val vm = viewModel()

        vm.openDocument(document)

        assertTrue(downloads.enqueued.isEmpty())
        assertTrue(vm.documentOpen.value is DocumentOpen.Ready)
    }

    @Test
    fun `a copy of a different size is downloaded afresh`() {
        downloads.put(document.path, LocalDownload.STATUS_COMPLETED, totalBytes = 4)
        val vm = viewModel()

        vm.openDocument(document)

        assertEquals(listOf(document.path), downloads.deleted)
        assertEquals(listOf(document.path), downloads.enqueued)
    }

    @Test
    fun `an app package is never downloaded to be opened`() {
        val vm = viewModel()

        vm.openDocument(document.copy(name = "tool.apk", extension = "apk"))
        vm.openDocument(document.copy(mimeType = "application/vnd.android.package-archive"))

        assertTrue(downloads.enqueued.isEmpty())
        assertEquals(DocumentOpen.Idle, vm.documentOpen.value)
    }

    private fun folder(path: String) =
        FileEntry(path = path, name = path.substringAfterLast('/'), isDirectory = true)

    @Test
    fun `breadcrumbs never show or open a parent of the shared folder`() {
        val vm = viewModel("filter" to "folders")

        vm.navigateToFolder(folder("/home/alice/Music"))
        vm.navigateToFolder(folder("/home/alice/Music/Jazz"))
        assertEquals(listOf("Home", "Music", "Jazz"), vm.breadcrumbs.value)

        vm.navigateToBreadcrumb(1)
        assertEquals("/home/alice/Music", vm.currentPath.value)
        assertEquals(listOf("Home", "Music"), vm.breadcrumbs.value)

        vm.navigateBack()
        assertEquals("", vm.currentPath.value)
        assertEquals(listOf("Home"), vm.breadcrumbs.value)
    }

    @Test
    fun `a folder opened directly starts its breadcrumbs at the shared folder`() {
        files.folders[""] = listOf(folder("/home/alice/Music"))

        val vm = viewModel("path" to "/home/alice/Music/Jazz")

        assertEquals(listOf("Home", "Music", "Jazz"), vm.breadcrumbs.value)
        vm.navigateToBreadcrumb(1)
        assertEquals("/home/alice/Music", vm.currentPath.value)
    }

    @Test
    fun `share text starts at the shared folder`() = runTest(UnconfinedTestDispatcher()) {
        files.folders[""] = listOf(folder("/home/alice/Docs"))
        val vm = viewModel()
        val requests = mutableListOf<ShareRequest>()
        backgroundScope.launch { vm.shareRequests.collect { requests += it } }

        vm.shareFile(document)

        assertEquals(listOf(ShareRequest("Docs/report.pdf", "report.pdf")), requests)
    }
}
