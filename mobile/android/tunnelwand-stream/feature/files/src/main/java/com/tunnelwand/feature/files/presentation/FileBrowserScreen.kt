package com.tunnelwand.feature.files.presentation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tunnelwand.core.designsystem.component.TwAlertBanner
import com.tunnelwand.core.designsystem.component.TwAlertType
import com.tunnelwand.core.designsystem.component.TwChip
import com.tunnelwand.core.designsystem.component.TwChipVariant
import com.tunnelwand.core.designsystem.component.TwDivider
import com.tunnelwand.core.designsystem.component.TwEmptyState
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TwSpacing
import com.tunnelwand.core.model.FileEntry
import com.tunnelwand.core.model.isMedia
import com.tunnelwand.core.model.isPlayableVideo
import com.tunnelwand.core.ui.rememberNotificationPermissionRequester
import com.tunnelwand.feature.files.BrowseMode
import com.tunnelwand.feature.files.FilesViewModel
import com.tunnelwand.feature.files.FilterType
import com.tunnelwand.feature.files.R
import com.tunnelwand.feature.files.SortMode
import com.tunnelwand.feature.files.ViewMode
import com.tunnelwand.feature.files.presentation.component.BreadcrumbRow
import com.tunnelwand.feature.files.presentation.component.FileListItem
import com.tunnelwand.feature.files.presentation.component.FolderListItem

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileBrowserScreen(
    onNavigateToSearch: () -> Unit,
    onFileClick: (FileEntry) -> Unit,
    onBack: () -> Unit,
    /**
     * Non-null when opened from Watch Together to pick this session's video.
     * Drives the top bar title, a "picking a video" banner, and restricts
     * tappable rows to videos (Watch Together has no audio-sync support).
     * The picker also always uses raw folder browsing — see [BrowseMode] —
     * rather than opting into the indexed Library view.
     */
    pickForSessionId: String? = null,
    filter: String? = null,
    viewModel: FilesViewModel = hiltViewModel(),
) {
    val isPickerMode = pickForSessionId != null
    val files by viewModel.files.collectAsStateWithLifecycle()
    val totalUnfilteredCount by viewModel.totalUnfilteredCount.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val browseMode by viewModel.browseMode.collectAsStateWithLifecycle()
    val currentPath by viewModel.currentPath.collectAsStateWithLifecycle()
    val viewMode by viewModel.viewMode.collectAsStateWithLifecycle()
    val sortMode by viewModel.sortMode.collectAsStateWithLifecycle()
    val filterType by viewModel.filterType.collectAsStateWithLifecycle()
    val showAllFiles by viewModel.showAllFiles.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()
    val breadcrumbs by viewModel.breadcrumbs.collectAsStateWithLifecycle()
    val pullToRefreshState = rememberPullToRefreshState()
    val snackbarHostState = remember { SnackbarHostState() }
    // Notifications are only useful once a download exists to report on, so
    // this is requested contextually right here instead of upfront in
    // onboarding's PermissionsScreen.
    val requestNotificationPermission = rememberNotificationPermissionRequester()

    // Back within this screen (system Back or the on-screen arrow) only
    // applies while browsing folders: it goes up one level, or — at the
    // folder root — back to the primary Library view (see
    // FilesViewModel.navigateBack). In Library mode, or Watch Together's
    // picker at its own root, false is returned and the caller (onBack)
    // leaves the screen instead.
    val canGoBackWithinScreen = browseMode == BrowseMode.Folders

    FileActionEffects(viewModel, snackbarHostState)

    BackHandler(enabled = canGoBackWithinScreen) {
        if (!viewModel.navigateBack()) onBack()
    }

    Scaffold(
        modifier = Modifier.navigationBarsPadding(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            FileBrowserTopAppBar(
                title = if (isPickerMode) {
                    stringResource(R.string.files_picker_title)
                } else {
                    stringResource(
                        when (filter) {
                            "audio" -> R.string.files_music_title
                            "folders" -> R.string.files_folders_title
                            else -> R.string.files_library_title
                        },
                    )
                },
                viewMode = viewMode,
                onToggleViewMode = { viewModel.toggleViewMode() },
                onSearchClick = onNavigateToSearch,
                showBack = true,
                onBack = {
                    if (!viewModel.navigateBack()) onBack()
                },
                browseMode = browseMode,
                onToggleBrowseMode = {
                    viewModel.setBrowseMode(
                        if (browseMode == BrowseMode.Library) BrowseMode.Folders else BrowseMode.Library,
                    )
                },
                // The picker has no Library view to switch into — see the
                // [pickForSessionId] doc above — so it never shows the toggle.
                showBrowseModeToggle = !isPickerMode && filter != "audio" && filter != "folders",
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (isPickerMode) {
                // Mirrors the desktop library's picker-mode banner: this
                // screen was reached from Watch Together to attach a video
                // to a session, not to browse for solo playback.
                TwAlertBanner(
                    message = stringResource(R.string.files_picker_banner_message),
                    type = TwAlertType.Info,
                    actionLabel = stringResource(R.string.action_cancel),
                    onAction = onBack,
                    modifier = Modifier
                        .padding(TwSpacing.md)
                        .testTag("filebrowser-picker-banner"),
                )
            }
            PullToRefreshBox(
                isRefreshing = isLoading,
                onRefresh = { viewModel.refresh() },
                state = pullToRefreshState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                FileBrowserContent(
                    browseMode = browseMode,
                    currentPath = currentPath,
                    filterType = filterType,
                    onFilterSelected = { viewModel.setFilter(it) },
                    showAllFiles = showAllFiles,
                    onShowAllFilesChange = { viewModel.setShowAllFiles(it) },
                    breadcrumbs = breadcrumbs,
                    onBreadcrumbClick = { viewModel.navigateToBreadcrumb(it) },
                    sortMode = sortMode,
                    onSortSelected = { viewModel.setSort(it) },
                    isLoading = isLoading,
                    errorMessage = errorMessage,
                    files = files,
                    totalUnfilteredCount = totalUnfilteredCount,
                    onRetry = { viewModel.refresh() },
                    onBrowseFolders = { viewModel.setBrowseMode(BrowseMode.Folders) },
                    onFolderClick = { viewModel.navigateToFolder(it) },
                    onFileClick = onFileClick,
                    onDownload = {
                        requestNotificationPermission()
                        viewModel.downloadFile(it)
                    },
                    onShare = { viewModel.shareFile(it) },
                    onOpenDocument = { viewModel.openDocument(it) },
                    restrictToVideoOnly = isPickerMode,
                )
            }
        }
    }
}

// ── Top App Bar ─────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileBrowserTopAppBar(
    viewMode: ViewMode,
    onToggleViewMode: () -> Unit,
    onSearchClick: () -> Unit,
    showBack: Boolean,
    onBack: () -> Unit,
    browseMode: BrowseMode,
    onToggleBrowseMode: () -> Unit,
    showBrowseModeToggle: Boolean,
    title: String = stringResource(R.string.files_library_title),
) {
    TopAppBar(
        title = {
            Text(
                text = title,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
            )
        },
        navigationIcon = {
            if (showBack) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = TwIcons.Back,
                        contentDescription = stringResource(R.string.content_desc_back),
                    )
                }
            }
        },
        actions = {
            if (showBrowseModeToggle) {
                val switchingToFolders = browseMode == BrowseMode.Library
                IconButton(onClick = onToggleBrowseMode) {
                    Icon(
                        imageVector = if (switchingToFolders) TwIcons.FolderOutlined else TwIcons.VideoLibraryOutlined,
                        contentDescription = if (switchingToFolders) {
                            stringResource(R.string.files_browse_folders)
                        } else {
                            stringResource(R.string.files_toggle_library)
                        },
                    )
                }
            }
            IconButton(onClick = onSearchClick) {
                Icon(
                    imageVector = TwIcons.Search,
                    contentDescription = stringResource(R.string.content_desc_search),
                )
            }
            IconButton(onClick = onToggleViewMode) {
                Icon(
                    imageVector = when (viewMode) {
                        ViewMode.List -> TwIcons.Grid
                        ViewMode.Grid -> TwIcons.List
                    },
                    contentDescription = stringResource(R.string.content_desc_toggle_view),
                )
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            titleContentColor = MaterialTheme.colorScheme.onBackground,
            actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
        ),
    )
}

// ── Filter + Sort Row ───────────────────────────────────────────────────────

@Composable
internal fun FilterType.label(): String = when (this) {
    FilterType.Videos -> stringResource(R.string.filter_videos)
    FilterType.Audio -> stringResource(R.string.filter_audio)
    FilterType.Folders -> stringResource(R.string.filter_folders)
    FilterType.All -> stringResource(R.string.filter_all)
}

@Composable
private fun SortMode.label(): String = when (this) {
    SortMode.Name -> stringResource(R.string.sort_name)
    SortMode.Date -> stringResource(R.string.sort_date)
    SortMode.Size -> stringResource(R.string.sort_size)
    SortMode.Type -> stringResource(R.string.sort_type)
}

/**
 * A single row: scrollable filter chips (plus a "Show all files" chip) on the
 * left, a sort menu button on the right — replacing what used to be two
 * stacked chip rows (filters, then a second row of sort chips whose labels
 * were raw [SortMode] enum names).
 */
@Composable
private fun FilterAndSortRow(
    selectedFilter: FilterType,
    onFilterSelected: (FilterType) -> Unit,
    showAllFiles: Boolean,
    onShowAllFilesChange: (Boolean) -> Unit,
    selectedSort: SortMode,
    onSortSelected: (SortMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(TwSpacing.xs),
        ) {
            FilterType.entries.forEach { filter ->
                TwChip(
                    label = filter.label(),
                    variant = TwChipVariant.Filter,
                    selected = filter == selectedFilter,
                    onSelectedChange = { onFilterSelected(filter) },
                )
            }
            TwChip(
                label = stringResource(R.string.filter_show_all_files),
                variant = TwChipVariant.Filter,
                selected = showAllFiles,
                onSelectedChange = onShowAllFilesChange,
            )
        }

        Spacer(Modifier.width(TwSpacing.xs))

        SortMenuButton(selectedSort = selectedSort, onSortSelected = onSortSelected)
    }
}

@Composable
private fun SortMenuButton(
    selectedSort: SortMode,
    onSortSelected: (SortMode) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        TwChip(
            label = stringResource(R.string.sort_chip_label, selectedSort.label()),
            variant = TwChipVariant.Outlined,
            leadingIcon = TwIcons.DropDown,
            onClick = { expanded = true },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            SortMode.entries.forEach { sort ->
                DropdownMenuItem(
                    text = { Text(sort.label()) },
                    onClick = {
                        expanded = false
                        onSortSelected(sort)
                    },
                    leadingIcon = if (sort == selectedSort) {
                        { Icon(TwIcons.Check, contentDescription = null) }
                    } else {
                        null
                    },
                )
            }
        }
    }
}

// ── File List ───────────────────────────────────────────────────────────────

/**
 * Hosts the filter/breadcrumb/sort header rows AND the file rows in a single
 * scrollable [LazyColumn], rather than a fixed (non-scrolling) `Column` of
 * header rows stacked above a separately-scrolling list.
 *
 * BUG THIS FIXES: with the old two-container layout, a plain `Column` gives
 * a trailing unweighted child (the file `LazyColumn`) only whatever height is
 * left over after its earlier siblings (Filter/Breadcrumb/Sort rows + divider)
 * are measured. In a short landscape viewport — especially inside a subfolder,
 * which adds the extra Filter row not shown at the library root — those fixed
 * header rows could consume nearly all available height, leaving the file
 * list a sliver a few dozen px tall: too small to render even one ~64dp row.
 * The list silently went blank with no loading spinner, no error, and no
 * "No files found" empty state, because `files` was never actually empty —
 * it was a pure layout/measurement starvation, not a data or ViewModel
 * lifecycle bug.
 *
 * Folding the header rows into the same `LazyColumn` as the file rows means
 * the list is never denied space by its header: the header simply scrolls
 * with the rest of the content, and file rows stay reachable by scrolling
 * even in a squeezed landscape viewport.
 */
@Composable
private fun FileBrowserContent(
    browseMode: BrowseMode,
    currentPath: String,
    filterType: FilterType,
    onFilterSelected: (FilterType) -> Unit,
    showAllFiles: Boolean,
    onShowAllFilesChange: (Boolean) -> Unit,
    breadcrumbs: List<String>,
    onBreadcrumbClick: (Int) -> Unit,
    sortMode: SortMode,
    onSortSelected: (SortMode) -> Unit,
    isLoading: Boolean,
    errorMessage: String?,
    files: List<FileEntry>,
    totalUnfilteredCount: Int,
    onRetry: () -> Unit,
    onBrowseFolders: () -> Unit,
    onFolderClick: (FileEntry) -> Unit,
    onFileClick: (FileEntry) -> Unit,
    onDownload: (FileEntry) -> Unit,
    onShare: (FileEntry) -> Unit,
    onOpenDocument: (FileEntry) -> Unit,
    /** Watch Together has no audio-sync support, so picker mode only allows video taps. */
    restrictToVideoOnly: Boolean = false,
) {
    // The filter (or "Show all files" being off) hid every result even
    // though the folder/library isn't actually empty — distinct from "there
    // is genuinely nothing here".
    val isFilterHidingContent = totalUnfilteredCount > 0 && files.isEmpty()

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            FilterAndSortRow(
                selectedFilter = filterType,
                onFilterSelected = onFilterSelected,
                showAllFiles = showAllFiles,
                onShowAllFilesChange = onShowAllFilesChange,
                selectedSort = sortMode,
                onSortSelected = onSortSelected,
                modifier = Modifier.padding(horizontal = TwSpacing.md, vertical = TwSpacing.xs),
            )
        }

        if (browseMode == BrowseMode.Folders) {
            item {
                BreadcrumbRow(
                    segments = breadcrumbs,
                    onSegmentClick = onBreadcrumbClick,
                    modifier = Modifier.padding(horizontal = TwSpacing.md, vertical = TwSpacing.xs),
                )
            }
        }

        item { TwDivider() }

        when {
            isLoading && files.isEmpty() && errorMessage == null -> {
                item {
                    Box(
                        modifier = Modifier.fillParentMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }

            errorMessage != null -> {
                item {
                    TwEmptyState(
                        icon = TwIcons.Warning,
                        title = stringResource(R.string.empty_state_error_title),
                        subtitle = errorMessage,
                        actionLabel = stringResource(R.string.action_retry),
                        onAction = onRetry,
                        modifier = Modifier.fillParentMaxSize(),
                    )
                }
            }

            // The indexed Library is genuinely empty (nothing scanned or
            // played yet) — point at the one thing that always works.
            files.isEmpty() && browseMode == BrowseMode.Library && totalUnfilteredCount == 0 -> {
                item {
                    TwEmptyState(
                        icon = TwIcons.VideoLibraryOutlined,
                        title = stringResource(R.string.empty_state_library_title),
                        subtitle = stringResource(R.string.empty_state_library_subtitle),
                        actionLabel = stringResource(R.string.files_browse_folders),
                        onAction = onBrowseFolders,
                        modifier = Modifier.fillParentMaxSize(),
                    )
                }
            }

            isFilterHidingContent -> {
                item {
                    val noun = when (filterType) {
                        FilterType.Videos -> stringResource(R.string.filter_noun_videos)
                        FilterType.Audio -> stringResource(R.string.filter_noun_audio)
                        FilterType.Folders -> stringResource(R.string.filter_noun_folders)
                        FilterType.All -> stringResource(R.string.filter_noun_playable_media)
                    }
                    val scope = if (browseMode == BrowseMode.Folders) {
                        stringResource(R.string.scope_in_this_folder)
                    } else {
                        stringResource(R.string.scope_in_your_library)
                    }
                    TwEmptyState(
                        icon = TwIcons.FolderOpen,
                        title = stringResource(R.string.empty_state_filtered_title, noun, scope),
                        subtitle = if (!showAllFiles) {
                            stringResource(R.string.empty_state_filtered_subtitle)
                        } else {
                            null
                        },
                        actionLabel = if (!showAllFiles) {
                            stringResource(R.string.filter_show_all_files)
                        } else {
                            stringResource(R.string.action_refresh)
                        },
                        onAction = if (!showAllFiles) {
                            { onShowAllFilesChange(true) }
                        } else {
                            onRetry
                        },
                        modifier = Modifier.fillParentMaxSize(),
                    )
                }
            }

            files.isEmpty() -> {
                item {
                    TwEmptyState(
                        icon = TwIcons.FolderOpen,
                        title = if (currentPath.isBlank()) {
                            stringResource(R.string.empty_state_no_library_folders_title)
                        } else {
                            stringResource(R.string.empty_state_no_files_title)
                        },
                        subtitle = if (currentPath.isBlank()) {
                            stringResource(R.string.empty_state_no_library_folders_subtitle)
                        } else {
                            stringResource(R.string.empty_state_no_files_subtitle)
                        },
                        actionLabel = stringResource(R.string.action_refresh),
                        onAction = onRetry,
                        modifier = Modifier.fillParentMaxSize(),
                    )
                }
            }

            else -> {
                items(files, key = { it.path }) { entry ->
                    if (entry.isDirectory) {
                        FolderListItem(
                            entry = entry,
                            onClick = { onFolderClick(entry) },
                        )
                    } else {
                        // The picker only takes videos. Elsewhere a file that
                        // isn't media is opened by another app.
                        val opensElsewhere = !restrictToVideoOnly && !entry.isMedia
                        FileListItem(
                            entry = entry,
                            onClick = { if (opensElsewhere) onOpenDocument(entry) else onFileClick(entry) },
                            isClickable = !restrictToVideoOnly || entry.isPlayableVideo,
                            isDimmed = restrictToVideoOnly && !entry.isMedia,
                            onDownload = if (entry.isMedia || opensElsewhere) {
                                { onDownload(entry) }
                            } else {
                                null
                            },
                            onShare = { onShare(entry) },
                        )
                    }
                    TwDivider(modifier = Modifier.padding(horizontal = TwSpacing.md))
                }
                item {
                    Spacer(Modifier.height(TwSpacing.xxxxxl))
                }
            }
        }
    }
}
