package com.tunnelwand.feature.files.presentation

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import com.tunnelwand.core.ui.rememberNotificationPermissionRequester
import androidx.compose.runtime.remember
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tunnelwand.core.designsystem.component.TwChip
import com.tunnelwand.core.designsystem.component.TwChipVariant
import com.tunnelwand.core.designsystem.component.TwDivider
import com.tunnelwand.core.designsystem.component.TwEmptyState
import com.tunnelwand.core.designsystem.component.TwSearchBar
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.designsystem.theme.TwSpacing
import com.tunnelwand.core.model.FileEntry
import com.tunnelwand.core.model.isMedia
import com.tunnelwand.feature.files.FilesViewModel
import com.tunnelwand.feature.files.FilterType
import com.tunnelwand.feature.files.R
import com.tunnelwand.feature.files.presentation.component.FileListItem
import com.tunnelwand.feature.files.presentation.component.FolderListItem

@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onFileClick: (FileEntry) -> Unit,
    onFolderClick: (FileEntry) -> Unit,
    viewModel: FilesViewModel = hiltViewModel(),
) {
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
    val isSearching by viewModel.isSearching.collectAsStateWithLifecycle()
    val searchError by viewModel.searchError.collectAsStateWithLifecycle()
    val recentSearches by viewModel.recentSearches.collectAsStateWithLifecycle()
    val filterType by viewModel.filterType.collectAsStateWithLifecycle()
    val showAllFiles by viewModel.showAllFiles.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val requestNotificationPermission = rememberNotificationPermissionRequester()
    FileActionEffects(viewModel, snackbarHostState)

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column(modifier = Modifier.padding(top = TwSpacing.md)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = TwSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = {
                        viewModel.clearSearch()
                        onBack()
                    }) {
                        Icon(
                            imageVector = TwIcons.Back,
                            contentDescription = stringResource(R.string.content_desc_back),
                        )
                    }
                    TwSearchBar(
                        query = searchQuery,
                        onQueryChange = { viewModel.search(it) },
                        placeholder = stringResource(R.string.search_placeholder),
                        onSearch = { viewModel.search(searchQuery) },
                        onClear = { viewModel.clearSearch() },
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(TwSpacing.xs))
                }

                Spacer(Modifier.height(TwSpacing.xs))

                // Filter chips
                SearchFilterChips(
                    selectedFilter = filterType,
                    onFilterSelected = { viewModel.setFilter(it) },
                    showAllFiles = showAllFiles,
                    onShowAllFilesChange = { viewModel.setShowAllFiles(it) },
                    modifier = Modifier.padding(horizontal = TwSpacing.md),
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            TwDivider()

            when {
                searchQuery.isBlank() -> {
                    // Show recent searches
                    RecentSearchesSection(
                        searches = recentSearches,
                        onSearchClick = { viewModel.search(it) },
                        onClearHistory = { viewModel.clearSearchHistory() },
                    )
                }

                searchError != null -> {
                    TwEmptyState(
                        icon = TwIcons.Search,
                        title = stringResource(R.string.search_failed_title),
                        subtitle = searchError.orEmpty(),
                    )
                }

                searchResults.isEmpty() && isSearching -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }

                searchResults.isEmpty() -> {
                    TwEmptyState(
                        icon = TwIcons.Search,
                        title = stringResource(R.string.search_empty_title),
                        subtitle = stringResource(R.string.search_empty_subtitle),
                    )
                }

                else -> {
                    SearchResultsList(
                        results = searchResults,
                        onFileClick = onFileClick,
                        onFolderClick = onFolderClick,
                        onDownload = {
                            requestNotificationPermission()
                            viewModel.downloadFile(it)
                        },
                        onShare = { viewModel.shareFile(it) },
                        onOpenDocument = { viewModel.openDocument(it) },
                    )
                }
            }
        }
    }
}

// ── Search Filter Chips ─────────────────────────────────────────────────────

@Composable
private fun SearchFilterChips(
    selectedFilter: FilterType,
    onFilterSelected: (FilterType) -> Unit,
    showAllFiles: Boolean,
    onShowAllFilesChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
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
}

// ── Recent Searches ─────────────────────────────────────────────────────────

@Composable
private fun RecentSearchesSection(
    searches: List<String>,
    onSearchClick: (String) -> Unit,
    onClearHistory: () -> Unit,
) {
    val ext = TunnelWandTheme.extendedColors

    if (searches.isEmpty()) return

    Column(modifier = Modifier.padding(top = TwSpacing.md)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = TwSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.recent_searches_title),
                style = MaterialTheme.typography.titleSmall,
                color = ext.textMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onClearHistory) {
                Text(
                    text = stringResource(R.string.action_clear),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        searches.forEach { query ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSearchClick(query) }
                    .padding(horizontal = TwSpacing.md, vertical = TwSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = TwIcons.Search,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = ext.textMedium,
                )
                Spacer(Modifier.width(TwSpacing.sm))
                Text(
                    text = query,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

// ── Search Results ──────────────────────────────────────────────────────────

@Composable
private fun SearchResultsList(
    results: List<FileEntry>,
    onFileClick: (FileEntry) -> Unit,
    onFolderClick: (FileEntry) -> Unit,
    onDownload: (FileEntry) -> Unit,
    onShare: (FileEntry) -> Unit,
    onOpenDocument: (FileEntry) -> Unit,
) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(results, key = { it.path }) { entry ->
            if (entry.isDirectory) {
                FolderListItem(
                    entry = entry,
                    onClick = { onFolderClick(entry) },
                )
            } else {
                FileListItem(
                    entry = entry,
                    onClick = { if (entry.isMedia) onFileClick(entry) else onOpenDocument(entry) },
                    onDownload = { onDownload(entry) },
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
