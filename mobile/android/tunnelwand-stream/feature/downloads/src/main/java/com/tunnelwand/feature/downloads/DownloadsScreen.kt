package com.tunnelwand.feature.downloads

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tunnelwand.core.designsystem.component.TwBadge
import com.tunnelwand.core.designsystem.component.TwBadgeVariant
import com.tunnelwand.core.designsystem.component.TwChip
import com.tunnelwand.core.designsystem.component.TwChipVariant
import com.tunnelwand.core.designsystem.component.TwEmptyState
import com.tunnelwand.core.designsystem.component.TwIconButton
import com.tunnelwand.core.designsystem.component.TwProgressBar
import com.tunnelwand.core.designsystem.component.TwTopAppBar
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.designsystem.theme.TwSpacing

@Composable
fun DownloadsScreen(
    onPlay: (String) -> Unit = {},
    viewModel: DownloadsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Derive from the collected uiState (not the non-reactive ViewModel getter) so the
    // list recomposes when the downloads Flow emits.
    val filtered = filterDownloads(uiState.downloads, uiState.filter)

    var pendingDeleteId by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.errorMessage) {
        val message = uiState.errorMessage
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            viewModel.dismissError()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TwTopAppBar(
                title = stringResource(R.string.downloads_title),
                actionIcon = Icons.Filled.FilterList,
                onActionClick = { /* TODO: filter menu */ },
                actionContentDescription = stringResource(R.string.content_desc_filter),
            )
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
        ) {
            // Filter chips
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TwSpacing.md, vertical = TwSpacing.xs),
                horizontalArrangement = Arrangement.spacedBy(TwSpacing.xs),
            ) {
                val filters = DownloadFilter.entries
                items(filters) { filter ->
                    TwChip(
                        label = filter.name.lowercase().replaceFirstChar { it.uppercase() },
                        variant = TwChipVariant.Filter,
                        selected = uiState.filter == filter,
                        onSelectedChange = { viewModel.setFilter(filter) },
                    )
                }
            }

            Spacer(Modifier.height(TwSpacing.xs))

            if (filtered.isEmpty()) {
                TwEmptyState(
                    icon = TwIcons.Download,
                    title = stringResource(R.string.downloads_empty_title),
                    subtitle = stringResource(R.string.downloads_empty_subtitle),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(filtered, key = { it.id }) { item ->
                        DownloadListItem(
                            item = item,
                            onPlay = { onPlay(item.id) },
                            onPause = { viewModel.pauseDownload(item.id) },
                            onResume = { viewModel.resumeDownload(item.id) },
                            onCancel = { viewModel.cancelDownload(item.id) },
                            onDelete = { pendingDeleteId = item.id },
                            onRetry = { viewModel.retryDownload(item.id) },
                        )
                    }
                }
            }
        }
    }

    pendingDeleteId?.let { id ->
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            title = { Text(stringResource(R.string.delete_download_dialog_title)) },
            text = { Text(stringResource(R.string.delete_download_dialog_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteDownload(id)
                        pendingDeleteId = null
                    },
                ) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteId = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun DownloadListItem(
    item: DownloadItem,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onRetry: () -> Unit,
) {
    val ext = TunnelWandTheme.extendedColors
    val progress = if (item.sizeBytes > 0) {
        item.downloadedBytes.toFloat() / item.sizeBytes.toFloat()
    } else {
        0f
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TwSpacing.md, vertical = TwSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Thumbnail placeholder
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.material3.Icon(
                imageVector = Icons.Filled.InsertDriveFile,
                contentDescription = null,
                tint = ext.textDisabled,
                modifier = Modifier.size(28.dp),
            )
        }

        Spacer(Modifier.width(TwSpacing.sm))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.filename,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(TwSpacing.xxxs))

            if (item.status == DownloadStatus.DOWNLOADING || item.status == DownloadStatus.PAUSED) {
                TwProgressBar(progress = { progress })
                Spacer(Modifier.height(TwSpacing.xxxs))
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = formatSize(item.downloadedBytes) + " / " + formatSize(item.sizeBytes),
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.textMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(TwSpacing.xs))
                TwBadge(
                    label = item.status.name.lowercase().replaceFirstChar { it.uppercase() },
                    variant = when (item.status) {
                        DownloadStatus.COMPLETED -> TwBadgeVariant.Success
                        DownloadStatus.DOWNLOADING -> TwBadgeVariant.Info
                        DownloadStatus.PAUSED -> TwBadgeVariant.Warning
                        DownloadStatus.FAILED -> TwBadgeVariant.Error
                        DownloadStatus.PENDING -> TwBadgeVariant.Info
                    },
                )
            }
        }

        // Action buttons
        when (item.status) {
            DownloadStatus.DOWNLOADING -> {
                TwIconButton(
                    icon = TwIcons.Pause,
                    contentDescription = stringResource(R.string.content_desc_pause),
                    onClick = onPause,
                )
                TwIconButton(
                    icon = TwIcons.Close,
                    contentDescription = stringResource(R.string.action_cancel),
                    onClick = onCancel,
                )
            }
            DownloadStatus.PAUSED -> {
                TwIconButton(
                    icon = TwIcons.Play,
                    contentDescription = stringResource(R.string.content_desc_resume),
                    onClick = onResume,
                )
                TwIconButton(
                    icon = TwIcons.Close,
                    contentDescription = stringResource(R.string.action_cancel),
                    onClick = onCancel,
                )
            }
            DownloadStatus.COMPLETED -> {
                if (item.isPlayable) {
                    TwIconButton(
                        icon = TwIcons.Play,
                        contentDescription = stringResource(R.string.content_desc_play),
                        onClick = onPlay,
                    )
                }
                TwIconButton(
                    icon = TwIcons.Delete,
                    contentDescription = stringResource(R.string.action_delete),
                    onClick = onDelete,
                )
            }
            DownloadStatus.FAILED -> {
                TwIconButton(
                    icon = TwIcons.Refresh,
                    contentDescription = stringResource(R.string.content_desc_retry),
                    onClick = onRetry,
                )
                TwIconButton(
                    icon = TwIcons.Delete,
                    contentDescription = stringResource(R.string.action_delete),
                    onClick = onDelete,
                )
            }
            DownloadStatus.PENDING -> {
                TwIconButton(
                    icon = TwIcons.Close,
                    contentDescription = stringResource(R.string.action_cancel),
                    onClick = onCancel,
                )
            }
        }
    }
}

private fun formatSize(bytes: Long): String {
    return when {
        bytes >= 1_000_000_000 -> "%.1f GB".format(bytes / 1_000_000_000.0)
        bytes >= 1_000_000 -> "%.1f MB".format(bytes / 1_000_000.0)
        bytes >= 1_000 -> "%.1f KB".format(bytes / 1_000.0)
        else -> "$bytes B"
    }
}
