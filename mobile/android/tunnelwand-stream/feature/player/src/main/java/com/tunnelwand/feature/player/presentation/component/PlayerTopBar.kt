package com.tunnelwand.feature.player.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Downloading
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Headset
import androidx.compose.material.icons.filled.ListAlt
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TwSpacing
import com.tunnelwand.core.model.LocalDownload
import com.tunnelwand.feature.player.R

/**
 * Top overlay: keeps the most-useful actions one tap away inline, with a
 * single ⋮ holding everything else. Bigger naked icons + gradient-fade-to-
 * clear background give the streaming-app feel without hiding actions in a
 * menu.
 *
 *   [← Back] [Title (expand)] [🔒] [📷] [✂] [1×] [⋮]
 *
 * The Speed control shows the live multiplier (1×, 1.5×, etc) and opens an
 * inline quick-picker.
 */
// The menus use white text over the video, so they stay dark in either theme.
private val PlayerMenuBackground = Color(0xFF1F1D1B)

@Composable
fun PlayerTopBar(
    title: String,
    isFavorite: Boolean,
    isLocked: Boolean,
    playbackSpeed: Float,
    volumePercent: Int,
    onVolumeChange: (Int) -> Unit,
    onBack: () -> Unit,
    onToggleLock: () -> Unit,
    onScreenshot: () -> Unit,
    onCrop: () -> Unit,
    onSpeedChange: (Float) -> Unit,
    onSubtitles: () -> Unit,
    onAudioTrack: () -> Unit,
    onPlaybackSettings: () -> Unit,
    onChapters: () -> Unit,
    onPlaylist: () -> Unit,
    onBookmarks: () -> Unit,
    onEqualizer: () -> Unit,
    onSleepTimer: () -> Unit,
    onPiP: () -> Unit,
    onFavorite: () -> Unit,
    onInfo: () -> Unit,
    onShare: () -> Unit,
    onAspectRatioCycle: () -> Unit,
    onDownload: () -> Unit,
    downloadStatus: String?,
    modifier: Modifier = Modifier,
    onWatchTogether: () -> Unit = {},
    /** Null when this video wasn't opened from a Watch Together session. */
    watchTogetherStatus: String? = null,
    onAnyMenuExpandedChange: (Boolean) -> Unit = {},
) {
    var speedExpanded by remember { mutableStateOf(false) }
    var overflowExpanded by remember { mutableStateOf(false) }
    var volumeExpanded by remember { mutableStateOf(false) }

    // The screen-level controls auto-hide timer must not fire while any of
    // this bar's dropdowns (volume / speed / overflow) are open — otherwise
    // the whole bar (and the popup it's hosting) fades out mid-interaction
    // and an in-flight tap can fall through to the player surface
    // underneath instead of reaching the menu item. See VideoPlayerScreen's
    // auto-hide LaunchedEffect, which keys off this callback.
    val anyMenuExpanded = speedExpanded || overflowExpanded || volumeExpanded
    LaunchedEffect(anyMenuExpanded) {
        onAnyMenuExpandedChange(anyMenuExpanded)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(MaterialTheme.colorScheme.scrim.copy(alpha = 0.55f), Color.Transparent),
                ),
            )
            .padding(horizontal = TwSpacing.sm, vertical = TwSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        // Back
        IconButton(onClick = onBack) {
            Icon(
                imageVector = TwIcons.Back,
                contentDescription = stringResource(R.string.action_back),
                tint = Color.White,
                modifier = Modifier.size(26.dp),
            )
        }

        // Title — large + bold so it reads from across the room
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )

        // Inline: Lock
        TopBarIcon(
            icon = if (isLocked) Icons.Filled.Lock else Icons.Filled.LockOpen,
            label = stringResource(if (isLocked) R.string.action_unlock else R.string.action_lock),
            onClick = onToggleLock,
        )

        // Inline: Screenshot
        TopBarIcon(
            icon = Icons.Filled.PhotoCamera,
            label = stringResource(R.string.action_screenshot),
            onClick = onScreenshot,
        )

        // Inline: Crop / Clip Maker
        TopBarIcon(
            icon = Icons.Filled.ContentCut,
            label = stringResource(R.string.action_clip_crop),
            onClick = onCrop,
        )

        // Inline: Volume (with VLC-style boost up to 200%)
        VolumeControl(
            volumePercent = volumePercent,
            onVolumeChange = onVolumeChange,
            expanded = volumeExpanded,
            onExpandedChange = { volumeExpanded = it },
        )

        // Inline: Speed (live label)
        Box {
            IconButton(onClick = { speedExpanded = true }) {
                Text(
                    text = formatSpeed(playbackSpeed),
                    color = Color.White,
                    fontSize = 14.sp,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            DropdownMenu(
                expanded = speedExpanded,
                onDismissRequest = { speedExpanded = false },
                modifier = Modifier.background(PlayerMenuBackground),
            ) {
                SpeedOptions.forEach { speed ->
                    DropdownMenuItem(
                        text = { Text(formatSpeed(speed), color = Color.White) },
                        leadingIcon = {
                            if (speed == playbackSpeed) {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = Color.White,
                                )
                            }
                        },
                        onClick = {
                            speedExpanded = false
                            onSpeedChange(speed)
                        },
                    )
                }
            }
        }

        // Overflow: everything else
        Box {
            IconButton(onClick = { overflowExpanded = true }) {
                Icon(
                    imageVector = TwIcons.MoreVert,
                    contentDescription = stringResource(R.string.action_more_options),
                    tint = Color.White,
                    modifier = Modifier.size(26.dp),
                )
            }
            DropdownMenu(
                expanded = overflowExpanded,
                onDismissRequest = { overflowExpanded = false },
                modifier = Modifier.background(PlayerMenuBackground),
            ) {
                // First item: starting a watch party from what you're already
                // watching is the natural entry point, and it was previously
                // buried near the bottom of this menu.
                MenuItem(
                    watchTogetherStatus?.let { stringResource(R.string.watch_together_with_status, it) }
                        ?: stringResource(R.string.watch_together),
                    Icons.Filled.People,
                ) {
                    overflowExpanded = false
                    if (watchTogetherStatus == null) onWatchTogether()
                }
                ThinDivider()
                MenuItem(stringResource(R.string.subtitles), Icons.Filled.ClosedCaption) {
                    overflowExpanded = false; onSubtitles()
                }
                MenuItem(stringResource(R.string.action_audio_track), Icons.Filled.Headset) {
                    overflowExpanded = false; onAudioTrack()
                }
                MenuItem(stringResource(R.string.aspect_ratio), Icons.Filled.AspectRatio) {
                    overflowExpanded = false; onAspectRatioCycle()
                }
                MenuItem(stringResource(R.string.action_playback_settings), Icons.Filled.Settings) {
                    overflowExpanded = false; onPlaybackSettings()
                }
                ThinDivider()
                MenuItem(stringResource(R.string.chapters), Icons.Filled.ListAlt) {
                    overflowExpanded = false; onChapters()
                }
                MenuItem(stringResource(R.string.action_playlist_queue), Icons.Filled.PlaylistPlay) {
                    overflowExpanded = false; onPlaylist()
                }
                MenuItem(stringResource(R.string.bookmarks), Icons.Filled.Bookmark) {
                    overflowExpanded = false; onBookmarks()
                }
                ThinDivider()
                MenuItem(stringResource(R.string.equalizer), Icons.Filled.Equalizer) {
                    overflowExpanded = false; onEqualizer()
                }
                MenuItem(stringResource(R.string.sleep_timer), Icons.Filled.Timer) {
                    overflowExpanded = false; onSleepTimer()
                }
                MenuItem(stringResource(R.string.action_picture_in_picture), Icons.Filled.Cast) {
                    overflowExpanded = false; onPiP()
                }
                MenuItem(
                    stringResource(
                        if (isFavorite) R.string.action_remove_from_favorites else R.string.action_add_to_favorites,
                    ),
                    if (isFavorite) TwIcons.Favorite else TwIcons.FavoriteBorder,
                ) {
                    overflowExpanded = false; onFavorite()
                }
                ThinDivider()
                MenuItem(stringResource(R.string.video_info), TwIcons.Info) {
                    overflowExpanded = false; onInfo()
                }
                MenuItem(stringResource(R.string.share), TwIcons.Share) {
                    overflowExpanded = false; onShare()
                }
                ThinDivider()
                val (downloadLabel, downloadIcon) = when (downloadStatus) {
                    LocalDownload.STATUS_COMPLETED ->
                        stringResource(R.string.download_status_downloaded) to Icons.Filled.DownloadDone
                    LocalDownload.STATUS_DOWNLOADING, LocalDownload.STATUS_PENDING ->
                        stringResource(R.string.download_status_downloading) to Icons.Filled.Downloading
                    else -> stringResource(R.string.action_download) to TwIcons.Download
                }
                MenuItem(downloadLabel, downloadIcon) {
                    overflowExpanded = false; onDownload()
                }
            }
        }
    }
}

/**
 * Inline volume control. The icon reflects the current level (off / normal /
 * boosted) and opens a dropdown with a 0–200% slider plus quick presets. The
 * portion above 100% is a VLC-style amplification (handled by LoudnessEnhancer).
 */
@Composable
private fun VolumeControl(
    volumePercent: Int,
    onVolumeChange: (Int) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
) {
    val icon = when {
        volumePercent == 0 -> Icons.AutoMirrored.Filled.VolumeOff
        volumePercent > 100 -> Icons.AutoMirrored.Filled.VolumeUp
        else -> Icons.AutoMirrored.Filled.VolumeDown
    }
    Box {
        IconButton(onClick = { onExpandedChange(true) }) {
            Icon(
                imageVector = icon,
                contentDescription = stringResource(R.string.action_volume),
                tint = if (volumePercent > 100) MaterialTheme.colorScheme.primary else Color.White,
                modifier = Modifier.size(22.dp),
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            modifier = Modifier.background(PlayerMenuBackground),
        ) {
            Column(
                modifier = Modifier
                    .width(240.dp)
                    .padding(horizontal = TwSpacing.md, vertical = TwSpacing.sm),
            ) {
                Text(
                    text = stringResource(R.string.label_volume_with_percent, volumePercent),
                    color = if (volumePercent > 100) MaterialTheme.colorScheme.primary else Color.White,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.labelLarge,
                )
                Slider(
                    value = volumePercent.toFloat(),
                    onValueChange = { onVolumeChange(it.toInt()) },
                    valueRange = 0f..200f,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(TwSpacing.xs),
                ) {
                    listOf(0, 100, 150, 200).forEach { preset ->
                        VolumePresetChip(
                            label = if (preset == 0) {
                                stringResource(R.string.action_mute)
                            } else {
                                stringResource(R.string.label_percent, preset)
                            },
                            selected = volumePercent == preset,
                            onClick = { onVolumeChange(preset) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VolumePresetChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .background(
                color = if (selected) {
                    Color.White
                } else {
                    Color.White.copy(alpha = 0.12f)
                },
                shape = RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            color = if (selected) MaterialTheme.colorScheme.scrim else Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun TopBarIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = Color.White,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun MenuItem(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(text, color = Color.White) },
        leadingIcon = {
            Icon(icon, contentDescription = null, tint = Color.White)
        },
        onClick = onClick,
    )
}

@Composable
private fun ThinDivider() {
    HorizontalDivider(
        color = Color.White.copy(alpha = 0.12f),
        thickness = 0.5.dp,
    )
}

private val SpeedOptions = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

private fun formatSpeed(speed: Float): String {
    val trimmed = if (speed % 1f == 0f) speed.toInt().toString() else "%.2f".format(speed).trimEnd('0').trimEnd('.')
    return "${trimmed}×"
}
