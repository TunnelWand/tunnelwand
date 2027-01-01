package com.tunnelwand.feature.player.presentation

import com.tunnelwand.core.domain.rule.SharedPath
import android.widget.Toast
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.tunnelwand.core.designsystem.component.TwTopAppBar
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.designsystem.theme.TwSpacing
import com.tunnelwand.core.model.Bookmark
import com.tunnelwand.feature.player.PlayerViewModel
import com.tunnelwand.feature.player.R
import com.tunnelwand.feature.player.presentation.component.formatTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

enum class BookmarkFilter { All, CurrentVideo }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BookmarksScreen(
    onBack: () -> Unit,
    onOpenVideo: (videoPath: String, positionMs: Long) -> Unit,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        viewModel.userMessage.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }

    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val videoInfo by viewModel.videoInfo.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf(BookmarkFilter.All) }
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }

    val filteredBookmarks = when (filter) {
        BookmarkFilter.All -> bookmarks
        BookmarkFilter.CurrentVideo -> bookmarks.filter { it.videoPath == (videoInfo?.path ?: "") }
    }

    Scaffold(
        topBar = {
            TwTopAppBar(
                title = stringResource(R.string.bookmarks),
                showBackButton = true,
                onBack = onBack,
                actionIcon = Icons.Filled.Add,
                onActionClick = { viewModel.addBookmark() },
                actionContentDescription = stringResource(R.string.action_add_bookmark),
            )
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
        ) {
            // Filter chips
            FlowRow(
                modifier = Modifier.padding(horizontal = TwSpacing.md, vertical = TwSpacing.xs),
                horizontalArrangement = Arrangement.spacedBy(TwSpacing.xs),
            ) {
                TwChip(
                    label = stringResource(R.string.filter_all),
                    variant = TwChipVariant.Filter,
                    selected = filter == BookmarkFilter.All,
                    onSelectedChange = { filter = BookmarkFilter.All },
                )
                TwChip(
                    label = stringResource(R.string.filter_current_video),
                    variant = TwChipVariant.Filter,
                    selected = filter == BookmarkFilter.CurrentVideo,
                    onSelectedChange = { filter = BookmarkFilter.CurrentVideo },
                )
            }

            if (filteredBookmarks.isEmpty()) {
                TwEmptyState(
                    icon = Icons.Filled.Bookmark,
                    title = stringResource(R.string.empty_bookmarks_title),
                    subtitle = stringResource(R.string.empty_bookmarks_subtitle),
                )
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(filteredBookmarks, key = { it.id }) { bookmark ->
                        BookmarkItem(
                            bookmark = bookmark,
                            onDelete = { pendingDeleteId = bookmark.id },
                            onClick = {
                                if (viewModel.isCurrentVideo(bookmark)) {
                                    viewModel.jumpTo(bookmark.timestamp)
                                    onBack()
                                } else {
                                    onOpenVideo(bookmark.videoPath, bookmark.timestamp)
                                }
                            },
                        )
                        TwDivider(modifier = Modifier.padding(horizontal = TwSpacing.md))
                    }
                    item { Spacer(Modifier.height(TwSpacing.xxxl)) }
                }
            }
        }
    }

    pendingDeleteId?.let { id ->
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            title = { Text(stringResource(R.string.dialog_delete_bookmark_title)) },
            text = { Text(stringResource(R.string.dialog_delete_bookmark_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.removeBookmark(id)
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
private fun BookmarkItem(
    bookmark: Bookmark,
    onDelete: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = TunnelWandTheme.extendedColors

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TwSpacing.md, vertical = TwSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Timestamp badge
        Text(
            text = formatTime(bookmark.timestamp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )

        Spacer(Modifier.width(TwSpacing.md))

        // Label and info
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = bookmark.label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = SharedPath.name(bookmark.videoPath),
                style = MaterialTheme.typography.bodySmall,
                color = ext.textMedium,
            )
            val localDate = bookmark.createdAt.toLocalDateTime(TimeZone.currentSystemDefault())
            Text(
                text = "${localDate.month.name.lowercase().replaceFirstChar { it.uppercase() }} ${localDate.dayOfMonth}, ${localDate.year}",
                style = MaterialTheme.typography.labelSmall,
                color = ext.textDisabled,
            )
        }

        // Delete button
        IconButton(onClick = onDelete, modifier = Modifier.size(40.dp)) {
            Icon(
                imageVector = TwIcons.Delete,
                contentDescription = stringResource(R.string.content_desc_delete_bookmark),
                tint = ext.textMedium,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
