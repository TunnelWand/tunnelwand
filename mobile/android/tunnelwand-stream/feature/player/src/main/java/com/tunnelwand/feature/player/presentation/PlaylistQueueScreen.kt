package com.tunnelwand.feature.player.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Shuffle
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tunnelwand.core.designsystem.component.TwBadge
import com.tunnelwand.core.designsystem.component.TwBadgeVariant
import com.tunnelwand.core.designsystem.component.TwCard
import com.tunnelwand.core.designsystem.component.TwChip
import com.tunnelwand.core.designsystem.component.TwChipVariant
import com.tunnelwand.core.designsystem.component.TwEmptyState
import com.tunnelwand.core.designsystem.component.TwTopAppBar
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.designsystem.theme.TwSpacing
import com.tunnelwand.core.model.Video
import com.tunnelwand.feature.player.PlayerViewModel
import com.tunnelwand.feature.player.R
import com.tunnelwand.feature.player.presentation.component.formatTime

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaylistQueueScreen(
    onBack: () -> Unit,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val queue by viewModel.playlistQueue.collectAsStateWithLifecycle()
    val currentIndex by viewModel.currentQueueIndex.collectAsStateWithLifecycle()
    val shuffleEnabled by viewModel.shuffleEnabled.collectAsStateWithLifecycle()
    val repeatEnabled by viewModel.repeatEnabled.collectAsStateWithLifecycle()
    val ext = TunnelWandTheme.extendedColors
    var pendingRemoveIndex by remember { mutableStateOf<Int?>(null) }

    Scaffold(
        topBar = {
            TwTopAppBar(
                title = stringResource(R.string.playlist),
                showBackButton = true,
                onBack = onBack,
                actions = {
                    IconButton(onClick = { viewModel.toggleShuffle() }) {
                        Icon(
                            imageVector = Icons.Filled.Shuffle,
                            contentDescription = stringResource(R.string.action_shuffle),
                            tint = if (shuffleEnabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    IconButton(onClick = { viewModel.toggleRepeat() }) {
                        Icon(
                            imageVector = Icons.Filled.Repeat,
                            contentDescription = stringResource(R.string.action_repeat),
                            tint = if (repeatEnabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                },
            )
        },
    ) { paddingValues ->
        if (queue.isEmpty()) {
            TwEmptyState(
                icon = TwIcons.VideoLibrary,
                title = stringResource(R.string.empty_playlist_title),
                subtitle = stringResource(R.string.empty_playlist_subtitle),
                modifier = Modifier.padding(paddingValues),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
            ) {
                // Now playing card
                item {
                    if (currentIndex in queue.indices) {
                        Spacer(Modifier.height(TwSpacing.md))
                        NowPlayingCard(
                            video = queue[currentIndex],
                            modifier = Modifier.padding(horizontal = TwSpacing.md),
                        )
                    }
                }

                // Action chips
                item {
                    Spacer(Modifier.height(TwSpacing.md))
                    FlowRow(
                        modifier = Modifier.padding(horizontal = TwSpacing.md),
                        horizontalArrangement = Arrangement.spacedBy(TwSpacing.xs),
                    ) {
                        TwChip(
                            label = stringResource(R.string.action_shuffle),
                            variant = TwChipVariant.Filter,
                            selected = shuffleEnabled,
                            leadingIcon = Icons.Filled.Shuffle,
                            onSelectedChange = { viewModel.toggleShuffle() },
                        )
                        TwChip(
                            label = stringResource(R.string.action_repeat),
                            variant = TwChipVariant.Filter,
                            selected = repeatEnabled,
                            leadingIcon = Icons.Filled.Repeat,
                            onSelectedChange = { viewModel.toggleRepeat() },
                        )
                        TwChip(
                            label = stringResource(R.string.action_clear),
                            variant = TwChipVariant.Outlined,
                            leadingIcon = TwIcons.Delete,
                            onClick = { viewModel.clearQueue() },
                        )
                    }
                    Spacer(Modifier.height(TwSpacing.md))
                }

                // Queue list
                itemsIndexed(queue, key = { index, video -> "${video.path}_$index" }) { index, video ->
                    if (index != currentIndex) {
                        QueueItem(
                            video = video,
                            index = index,
                            onRemove = { pendingRemoveIndex = index },
                            onClick = { viewModel.playFromQueue(index) },
                        )
                    }
                }

                item { Spacer(Modifier.height(TwSpacing.xxxl)) }
            }
        }
    }

    pendingRemoveIndex?.let { index ->
        AlertDialog(
            onDismissRequest = { pendingRemoveIndex = null },
            title = { Text(stringResource(R.string.dialog_remove_from_playlist_title)) },
            text = { Text(stringResource(R.string.dialog_remove_from_playlist_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.removeFromQueue(index)
                        pendingRemoveIndex = null
                    },
                ) {
                    Text(stringResource(R.string.action_remove), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemoveIndex = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun NowPlayingCard(
    video: Video,
    modifier: Modifier = Modifier,
) {
    val ext = TunnelWandTheme.extendedColors

    TwCard(
        containerColor = ext.primaryAccent,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Thumbnail placeholder
            Box(
                modifier = Modifier
                    .size(width = 80.dp, height = 50.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = TwIcons.Play,
                    contentDescription = null,
                    tint = ext.textDisabled,
                    modifier = Modifier.size(24.dp),
                )
            }

            Spacer(Modifier.width(TwSpacing.md))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = video.name,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(TwSpacing.xxxs))
                TwBadge(
                    label = stringResource(R.string.label_now_playing),
                    variant = TwBadgeVariant.Info,
                )
            }
        }
    }
}

@Composable
private fun QueueItem(
    video: Video,
    index: Int,
    onRemove: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = TunnelWandTheme.extendedColors

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TwSpacing.md, vertical = TwSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Drag handle
        Icon(
            imageVector = Icons.Filled.DragHandle,
            contentDescription = stringResource(R.string.content_desc_reorder),
            tint = ext.textDisabled,
            modifier = Modifier.size(24.dp),
        )

        Spacer(Modifier.width(TwSpacing.sm))

        // Thumbnail placeholder
        Box(
            modifier = Modifier
                .size(width = 64.dp, height = 40.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = TwIcons.VideoLibrary,
                contentDescription = null,
                tint = ext.textDisabled,
                modifier = Modifier.size(18.dp),
            )
        }

        Spacer(Modifier.width(TwSpacing.sm))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = video.name,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = formatTime(video.duration),
                style = MaterialTheme.typography.bodySmall,
                color = ext.textMedium,
            )
        }

        // Remove button
        IconButton(onClick = onRemove, modifier = Modifier.size(40.dp)) {
            Icon(
                imageVector = TwIcons.Close,
                contentDescription = stringResource(R.string.action_remove),
                tint = ext.textMedium,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
