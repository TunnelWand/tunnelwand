package com.tunnelwand.feature.files

import com.tunnelwand.core.common.launchCatching
import kotlinx.coroutines.Job
import kotlin.coroutines.cancellation.CancellationException
import com.tunnelwand.core.common.runCatchingCancellable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tunnelwand.core.common.Result
import com.tunnelwand.core.common.successOr
import com.tunnelwand.core.model.DownloadEnqueueResult
import com.tunnelwand.core.domain.port.DownloadsRepository
import com.tunnelwand.core.domain.port.FileRepository
import com.tunnelwand.core.domain.port.ServerRepository
import com.tunnelwand.core.domain.rule.ExternalOpen
import com.tunnelwand.core.domain.rule.SharedPath
import com.tunnelwand.core.domain.usecase.DisplayPathUseCase
import com.tunnelwand.core.model.LocalDownload
import com.tunnelwand.core.model.FileEntry
import com.tunnelwand.core.model.Server
import com.tunnelwand.core.model.isMedia
import com.tunnelwand.core.model.isPlayableAudio
import com.tunnelwand.core.model.isPlayableVideo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class ViewMode { List, Grid }
enum class SortMode { Name, Date, Size, Type }

/** Videos/Audio filter folders out of contention entirely (folders stay
 *  visible under every filter so drilling down to find a match is always
 *  possible); Folders shows only folders; All lifts every filter. */
enum class FilterType { Videos, Audio, Folders, All }

/**
 * [Library] is the desktop's indexed media library (`GET /api/v1/videos`) —
 * a flat list carrying real thumbnails, duration and resume progress — and
 * is the default, primary view. [Folders] is the raw, un-indexed filesystem
 * walk (`GET /api/v1/browse`) this screen used exclusively before: kept as a
 * secondary "Browse folders" mode for finding something the library hasn't
 * indexed yet (never scanned, never played).
 */
enum class BrowseMode { Library, Folders }

/** A request to open the system share sheet. [text] starts at the shared folder. */
data class ShareRequest(val text: String, val name: String)

/** A downloaded file on this device, ready to hand to another app. */
data class DownloadedDocument(val name: String, val location: String)

/** Where tapping a document has got to. */
sealed interface DocumentOpen {
    data object Idle : DocumentOpen

    /** [progress] is null until the size is known. */
    data class Downloading(val name: String, val progress: Float?) : DocumentOpen

    data class Ready(val document: DownloadedDocument) : DocumentOpen

    /** No installed app opens this type; sharing is offered instead. */
    data class NoApp(val document: DownloadedDocument) : DocumentOpen
}

@HiltViewModel
class FilesViewModel @Inject constructor(
    private val fileRepository: FileRepository,
    private val serverRepository: ServerRepository,
    private val downloadsRepository: DownloadsRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val initialPath: String = savedStateHandle["path"] ?: ""

    // Non-null only for Watch Together's video picker (see FileBrowserRoute).
    // The picker has always been a plain folder browse with no thumbnails
    // needed for a one-off pick, so it keeps that exact existing behavior
    // rather than opting into the new indexed Library view.
    private val pickForSessionId: String? = savedStateHandle["pickForSessionId"]

    // "audio" and "folders" open straight into folder browsing: the indexed
    // library lists videos only.
    private val startFilter: String? = savedStateHandle["filter"]
    private val startsInFolders = startFilter == "audio" || startFilter == "folders"

    val activeServer: StateFlow<Server?> = serverRepository.observeActiveServer()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _browseMode = MutableStateFlow(
        if (pickForSessionId != null || initialPath.isNotBlank() || startsInFolders) {
            BrowseMode.Folders
        } else {
            BrowseMode.Library
        },
    )
    val browseMode: StateFlow<BrowseMode> = _browseMode.asStateFlow()

    // Folders-mode-only; ignored entirely while browsing the flat Library.
    private val _currentPath = MutableStateFlow(initialPath)
    val currentPath: StateFlow<String> = _currentPath.asStateFlow()

    // The folders from the shared folder down to the current one. Nothing above
    // the shared folder is ever in here, so it can be neither shown nor opened.
    private val _trail = MutableStateFlow(SharedPath.crumbs(initialPath, emptyList()))

    private val _breadcrumbs = MutableStateFlow(breadcrumbsOf(_trail.value))
    val breadcrumbs: StateFlow<List<String>> = _breadcrumbs.asStateFlow()

    // Visited-folder back-stack. Back returns to where we came from rather than
    // deriving the parent from the path string — folder paths are absolute, so
    // string-splitting would walk ABOVE the library root (root is the special
    // blank "library folders" listing) and hit "Access denied".
    private val backStack = ArrayDeque<List<SharedPath.Crumb>>()

    private val _allFiles = MutableStateFlow<List<FileEntry>>(emptyList())

    private val _totalUnfilteredCount = MutableStateFlow(0)
    /** Count of entries loaded before the filter/show-all-files gate was
     *  applied — lets the empty state tell "nothing here" apart from
     *  "the filter hid everything". */
    val totalUnfilteredCount: StateFlow<Int> = _totalUnfilteredCount.asStateFlow()

    private val _files = MutableStateFlow<List<FileEntry>>(emptyList())
    val files: StateFlow<List<FileEntry>> = _files.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _viewMode = MutableStateFlow(ViewMode.List)
    val viewMode: StateFlow<ViewMode> = _viewMode.asStateFlow()

    private val _sortMode = MutableStateFlow(SortMode.Name)
    val sortMode: StateFlow<SortMode> = _sortMode.asStateFlow()

    // Defaults to Videos (this is a video-streaming app) and — unlike before —
    // is never reset by folder navigation: it persists for the life of this
    // screen, exactly like sort mode and view mode already did.
    private val _filterType = MutableStateFlow(
        when (startFilter) {
            "audio" -> FilterType.Audio
            "folders" -> FilterType.All
            else -> FilterType.Videos
        },
    )
    val filterType: StateFlow<FilterType> = _filterType.asStateFlow()

    // Off by default: this is a media app, so images, archives, documents and
    // the like are hidden until asked for. Tapping one opens it in another app.
    private val _showAllFiles = MutableStateFlow(false)
    val showAllFiles: StateFlow<Boolean> = _showAllFiles.asStateFlow()

    private val _allSearchResults = MutableStateFlow<List<FileEntry>>(emptyList())

    private val _searchResults = MutableStateFlow<List<FileEntry>>(emptyList())
    val searchResults: StateFlow<List<FileEntry>> = _searchResults.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private val _searchError = MutableStateFlow<String?>(null)
    val searchError: StateFlow<String?> = _searchError.asStateFlow()

    // Only the newest listing and search may publish; older ones are cancelled.
    private var loadJob: Job? = null
    private var searchJob: Job? = null

    // Transient user-facing messages (e.g. "Download started"), shown as a snackbar.
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    // One-shot share requests — the screen launches the system share sheet.
    private val _shareRequests = MutableSharedFlow<ShareRequest>(extraBufferCapacity = 1)
    val shareRequests: SharedFlow<ShareRequest> = _shareRequests.asSharedFlow()

    val recentSearches: StateFlow<List<String>> = fileRepository.getRecentSearches()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val displayPath = DisplayPathUseCase(fileRepository)

    private val _documentOpen = MutableStateFlow<DocumentOpen>(DocumentOpen.Idle)
    val documentOpen: StateFlow<DocumentOpen> = _documentOpen.asStateFlow()

    private var openJob: Job? = null
    private var discardJob: Job? = null

    // The download started for the document being opened, removed if cancelled.
    private var startedDownload: String? = null

    init {
        loadFiles()
        // Opened straight into a folder: find which shared folder holds it.
        if (initialPath.isNotBlank()) {
            viewModelScope.launch {
                val crumbs = displayPath.crumbs(initialPath)
                if (_currentPath.value == initialPath) showTrail(crumbs)
            }
        }
    }

    private fun breadcrumbsOf(trail: List<SharedPath.Crumb>) = listOf("Home") + trail.map { it.name }

    private fun showTrail(trail: List<SharedPath.Crumb>) {
        _trail.value = trail
        _breadcrumbs.value = breadcrumbsOf(trail)
        _currentPath.value = trail.lastOrNull()?.path.orEmpty()
    }

    /** Switches between the indexed Library view and raw folder browsing.
     *  Entering Folders mode always starts back at the folder root. */
    fun setBrowseMode(mode: BrowseMode) {
        if (_browseMode.value == mode) return
        _browseMode.value = mode
        if (mode == BrowseMode.Folders) {
            backStack.clear()
            showTrail(emptyList())
        }
        loadFiles()
    }

    fun navigateToFolder(folder: FileEntry) {
        backStack.addLast(_trail.value)
        showTrail(_trail.value + SharedPath.Crumb(folder.name, folder.path))
        loadFiles()
    }

    /**
     * Pop to the previously visited folder. At the Folders-mode root this
     * switches back to the primary Library view instead of leaving the
     * screen — "Browse folders" is a mode of this screen, not a separate
     * destination — UNLESS this is Watch Together's picker, which has no
     * Library view to fall back into: there, Back at the root returns false
     * so the caller leaves the screen (cancels picking), exactly as before.
     * Also returns false when already showing the Library view, so system
     * Back is left to the caller (e.g. leaving the Files tab).
     */
    fun navigateBack(): Boolean {
        if (_browseMode.value == BrowseMode.Library) return false
        val previous = backStack.removeLastOrNull()
        if (previous == null) {
            if (pickForSessionId != null || startsInFolders) return false
            setBrowseMode(BrowseMode.Library)
            return true
        }
        showTrail(previous)
        loadFiles()
        return true
    }

    /** [index] 0 is Home; the others are folders at or below a shared folder. */
    fun navigateToBreadcrumb(index: Int) {
        val target = _trail.value.take(index)
        // Jumping via the breadcrumb invalidates the linear back-stack; rebuild it
        // so Back from here still walks back toward the root one hop at a time.
        backStack.clear()
        if (target.isNotEmpty()) backStack.addLast(emptyList())
        showTrail(target)
        loadFiles()
    }

    fun search(query: String) {
        _searchQuery.value = query
        if (query.isBlank()) {
            clearSearch()
            // The field keeps what was typed, even if it is only spaces.
            _searchQuery.value = query
            return
        }
        searchJob?.cancel()
        _isSearching.value = true
        _searchError.value = null
        searchJob = viewModelScope.launch {
            // History is a convenience; the search goes ahead without it.
            runCatchingCancellable { fileRepository.saveSearchQuery(query) }
            val result = fileRepository.searchVideos(query)
            _allSearchResults.value = result.successOr(emptyList())
            applySearchFilter()
            if (result is Result.Error) {
                _searchError.value = result.message ?: "Search failed."
            }
            _isSearching.value = false
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        _searchQuery.value = ""
        _isSearching.value = false
        _searchError.value = null
        _allSearchResults.value = emptyList()
        _searchResults.value = emptyList()
    }

    fun clearSearchHistory() {
        viewModelScope.launchCatching({ report("Couldn't clear the search history") }) {
            fileRepository.clearSearchHistory()
        }
    }

    private fun report(message: String) {
        viewModelScope.launch { _messages.emit(message) }
    }

    fun setSort(mode: SortMode) {
        _sortMode.value = mode
        applyFilterAndSort()
    }

    fun setFilter(type: FilterType) {
        _filterType.value = type
        applyFilterAndSort()
        applySearchFilter()
    }

    fun setShowAllFiles(show: Boolean) {
        _showAllFiles.value = show
        // A Videos or Audio filter would still hide the files just asked for.
        if (show && _filterType.value in setOf(FilterType.Videos, FilterType.Audio)) {
            _filterType.value = FilterType.All
        }
        applyFilterAndSort()
        applySearchFilter()
    }

    fun setViewMode(mode: ViewMode) {
        _viewMode.value = mode
    }

    fun toggleViewMode() {
        _viewMode.value = when (_viewMode.value) {
            ViewMode.List -> ViewMode.Grid
            ViewMode.Grid -> ViewMode.List
        }
    }

    fun refresh() {
        loadFiles()
    }

    /** Download a library video onto the device for offline playback. */
    fun downloadFile(entry: FileEntry) {
        if (entry.isDirectory) return
        viewModelScope.launch {
            val message = try {
                when (downloadsRepository.enqueue(entry.path, entry.name)) {
                    DownloadEnqueueResult.Started -> "Downloading \"${entry.name}\""
                    DownloadEnqueueResult.AlreadyDownloading -> "\"${entry.name}\" is already downloading"
                    DownloadEnqueueResult.AlreadyDownloaded -> "\"${entry.name}\" is already downloaded"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                "Couldn't start download: ${e.message ?: "unknown error"}"
            }
            _messages.emit(message)
        }
    }

    /** Share a file's location within the shared folder via the system share sheet. */
    fun shareFile(entry: FileEntry) {
        if (entry.isDirectory) return
        viewModelScope.launch {
            _shareRequests.emit(ShareRequest(text = displayPath(entry.path), name = entry.name))
        }
    }

    /**
     * Downloads [entry] and offers it to another app. Ignored while a document
     * is already being opened, so a double tap starts one download.
     */
    fun openDocument(entry: FileEntry) {
        if (entry.isDirectory || _documentOpen.value != DocumentOpen.Idle) return
        if (ExternalOpen.isInstallable(entry.name, entry.mimeType)) {
            report("App packages can't be opened from TunnelWand")
            return
        }
        _documentOpen.value = DocumentOpen.Downloading(entry.name, progress = null)
        openJob = viewModelScope.launch {
            try {
                discardJob?.join()
                val location = fetch(entry)
                if (location != null) {
                    _documentOpen.value = DocumentOpen.Ready(DownloadedDocument(entry.name, location))
                } else {
                    failOpen("Couldn't download \"${entry.name}\"")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failOpen("Couldn't open \"${entry.name}\": ${e.message ?: "unknown error"}")
            }
        }
    }

    fun cancelDocumentOpen() {
        if (_documentOpen.value !is DocumentOpen.Downloading) return
        openJob?.cancel()
        _documentOpen.value = DocumentOpen.Idle
        startedDownload?.let { id ->
            startedDownload = null
            discardJob = viewModelScope.launchCatching({ report("Couldn't remove the partial download") }) {
                downloadsRepository.delete(id)
            }
        }
    }

    /** The other app is open, or the "no app" offer was closed. */
    fun finishDocumentOpen() {
        _documentOpen.value = DocumentOpen.Idle
    }

    fun onNoAppFound(document: DownloadedDocument) {
        _documentOpen.value = DocumentOpen.NoApp(document)
    }

    fun onOpenFailed(document: DownloadedDocument) {
        finishDocumentOpen()
        report("Couldn't open \"${document.name}\"")
    }

    private fun failOpen(message: String) {
        startedDownload = null
        _documentOpen.value = DocumentOpen.Idle
        report(message)
    }

    /** The location of a complete, current copy of [entry], or null if the download failed. */
    private suspend fun fetch(entry: FileEntry): String? {
        startedDownload = null
        var result = downloadsRepository.enqueue(entry.path, entry.name)
        if (result == DownloadEnqueueResult.AlreadyDownloaded) {
            val row = downloadsRepository.observeDownloads().first().find { it.videoPath == entry.path }
            val location = downloadsRepository.completedLocalPath(entry.path)
            // The copy may have been removed, or the desktop's file changed since.
            val changed = row != null && entry.size > 0 && row.totalBytes > 0 && row.totalBytes != entry.size
            if (row == null || (location != null && !changed)) return location
            val deleted = downloadsRepository.delete(row.id)
            if (deleted is Result.Error) return null
            result = downloadsRepository.enqueue(entry.path, entry.name)
        }

        val finished = downloadsRepository.observeDownloads()
            .map { rows -> rows.find { it.videoPath == entry.path } }
            .first { row ->
                if (row != null && result == DownloadEnqueueResult.Started) startedDownload = row.id
                val done = row == null ||
                    row.status == LocalDownload.STATUS_COMPLETED ||
                    row.status == LocalDownload.STATUS_FAILED
                if (!done) {
                    val progress = row?.progress?.takeIf { it > 0f }
                    _documentOpen.update { DocumentOpen.Downloading(entry.name, progress) }
                }
                done
            }
        startedDownload = null
        if (finished?.status != LocalDownload.STATUS_COMPLETED) return null
        return downloadsRepository.completedLocalPath(entry.path)
    }

    private fun loadFiles() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _isLoading.value = true
            val result = when (_browseMode.value) {
                BrowseMode.Library -> fileRepository.listLibraryVideos()
                BrowseMode.Folders -> fileRepository.browseFolder(_currentPath.value)
            }
            when (result) {
                is Result.Success -> {
                    _allFiles.value = result.data
                    _errorMessage.value = null
                    applyFilterAndSort()
                }

                is Result.Error -> {
                    _allFiles.value = emptyList()
                    _totalUnfilteredCount.value = 0
                    _files.value = emptyList()
                    _errorMessage.value = result.message
                        ?: result.exception.message
                        ?: "Unable to load files."
                }

                Result.Loading -> Unit
            }
            _isLoading.value = false
        }
    }

    private fun applyFilterAndSort() {
        _totalUnfilteredCount.value = _allFiles.value.size
        val filtered = filterEntries(_allFiles.value)

        // Sort (directories first, then sort within groups)
        val dirs = filtered.filter { it.isDirectory }
        val files = filtered.filter { !it.isDirectory }
        _files.value = sortEntries(dirs) + sortEntries(files)
    }

    private fun applySearchFilter() {
        _searchResults.value = filterEntries(_allSearchResults.value)
    }

    /**
     * Shared by folder browsing, the indexed Library, and search results:
     * hides non-media files unless [showAllFiles] is on, then applies the
     * active [FilterType] — folders always pass every filter but [Folders]
     * itself, so a Videos/Audio filter never hides the way *into* a match
     * that turns out to live one level down.
     */
    private fun filterEntries(entries: List<FileEntry>): List<FileEntry> {
        var result = entries
        if (!_showAllFiles.value) {
            result = result.filter { it.isDirectory || it.isMedia }
        }
        return when (_filterType.value) {
            FilterType.All -> result
            FilterType.Videos -> result.filter { it.isDirectory || it.isPlayableVideo }
            FilterType.Audio -> result.filter { it.isDirectory || it.isPlayableAudio }
            FilterType.Folders -> result.filter { it.isDirectory }
        }
    }

    private fun sortEntries(entries: List<FileEntry>): List<FileEntry> {
        return when (_sortMode.value) {
            SortMode.Name -> entries.sortedBy { it.name.lowercase() }
            SortMode.Date -> entries.sortedByDescending { it.modifiedAt }
            SortMode.Size -> entries.sortedByDescending { it.size }
            SortMode.Type -> entries.sortedBy { it.extension.lowercase() }
        }
    }
}
