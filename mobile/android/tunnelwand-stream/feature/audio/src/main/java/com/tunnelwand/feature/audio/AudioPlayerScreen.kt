package com.tunnelwand.feature.audio

import androidx.media3.common.PlaybackException
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.content.ComponentName
import androidx.core.content.ContextCompat
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.tunnelwand.feature.audio.service.AudioPlaybackService
import kotlinx.coroutines.delay
import com.tunnelwand.core.designsystem.component.TwSlider
import com.tunnelwand.core.designsystem.component.TwTopAppBar
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.designsystem.theme.TwSpacing

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun AudioPlayerScreen(
    onBack: () -> Unit,
    onNavigateToEqualizer: () -> Unit = {},
    viewModel: AudioViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val streamUrl by viewModel.streamUrl.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Playback lives in AudioPlaybackService so it keeps going when the screen
    // is gone / app is backgrounded, with a system "Now Playing" notification.
    // The screen drives that player through a MediaController bound to the service.
    var controller by remember { mutableStateOf<MediaController?>(null) }

    DisposableEffect(context) {
        val token = SessionToken(context, ComponentName(context, AudioPlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener(
            { controller = runCatching { future.get() }.getOrNull() },
            ContextCompat.getMainExecutor(context),
        )
        onDispose {
            // Release only the controller — the service (and playback) lives on.
            MediaController.releaseFuture(future)
            controller = null
        }
    }

    // Surface decode errors and dropped streams.
    DisposableEffect(controller) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) = viewModel.onPlaybackError()
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) viewModel.onPlaybackReady()
            }
        }
        controller?.addListener(listener)
        onDispose { controller?.removeListener(listener) }
    }

    // Load the resolved source into the service player once both are ready.
    // Keyed on the title too so the notification shows the right track name.
    LaunchedEffect(controller, streamUrl, uiState.trackTitle, uiState.artist) {
        val c = controller ?: return@LaunchedEffect
        if (streamUrl.isNotBlank() &&
            (c.playerError != null || c.currentMediaItem?.localConfiguration?.uri?.toString() != streamUrl)
        ) {
            val item = MediaItem.Builder()
                .setUri(streamUrl)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(uiState.trackTitle)
                        .setArtist(uiState.artist)
                        .build(),
                )
                .build()
            c.setMediaItem(item)
            c.prepare()
            c.playWhenReady = true
        }
    }

    // Reflect UI intent into the player.
    LaunchedEffect(controller, uiState.isPlaying) {
        val c = controller ?: return@LaunchedEffect
        if (uiState.isPlaying && !c.isPlaying) c.play()
        if (!uiState.isPlaying && c.isPlaying) c.pause()
    }
    LaunchedEffect(controller, uiState.repeatMode) {
        controller?.repeatMode = when (uiState.repeatMode) {
            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
            RepeatMode.ALL -> Player.REPEAT_MODE_ALL
            RepeatMode.OFF -> Player.REPEAT_MODE_OFF
        }
    }
    LaunchedEffect(controller, uiState.isShuffleEnabled) {
        controller?.shuffleModeEnabled = uiState.isShuffleEnabled
    }

    // Poll live position/duration/playing back into the ViewModel.
    LaunchedEffect(controller) {
        val c = controller ?: return@LaunchedEffect
        while (true) {
            viewModel.syncPlayback(
                positionMs = c.currentPosition,
                durationMs = c.duration.takeIf { it > 0L } ?: 0L,
                isPlaying = c.isPlaying,
            )
            delay(500L)
        }
    }

    Scaffold(
        topBar = {
            TwTopAppBar(
                title = stringResource(R.string.audio_now_playing_title),
                showBackButton = true,
                onBack = onBack,
            )
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = TwSpacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(TwSpacing.xl))

            // Album art area
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                if (!uiState.hasAlbumArt) {
                    Icon(
                        imageVector = Icons.Filled.MusicNote,
                        contentDescription = null,
                        modifier = Modifier.size(96.dp),
                        tint = TunnelWandTheme.extendedColors.textDisabled,
                    )
                }
            }

            Spacer(Modifier.height(TwSpacing.xxxl))

            // Track info
            Text(
                text = uiState.trackTitle,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(TwSpacing.xxxs))
            Text(
                text = "${uiState.artist} - ${uiState.album}",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                color = TunnelWandTheme.extendedColors.textMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            uiState.errorMessage?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(Modifier.height(TwSpacing.xl))

            // Seek bar
            TwSlider(
                value = if (uiState.durationMs > 0) {
                    uiState.currentPositionMs.toFloat() / uiState.durationMs.toFloat()
                } else {
                    0f
                },
                onValueChange = { fraction ->
                    val target = (fraction * uiState.durationMs).toLong()
                    controller?.seekTo(target)
                    viewModel.seekTo(target)
                },
            )

            // Time labels
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = formatTime(uiState.currentPositionMs),
                    style = MaterialTheme.typography.bodySmall,
                    color = TunnelWandTheme.extendedColors.textMedium,
                )
                Text(
                    text = formatTime(uiState.durationMs),
                    style = MaterialTheme.typography.bodySmall,
                    color = TunnelWandTheme.extendedColors.textMedium,
                )
            }

            Spacer(Modifier.height(TwSpacing.xl))

            // Main controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = viewModel::toggleShuffle) {
                    Icon(
                        imageVector = Icons.Filled.Shuffle,
                        contentDescription = stringResource(R.string.audio_shuffle_content_description),
                        tint = if (uiState.isShuffleEnabled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            TunnelWandTheme.extendedColors.textMedium
                        },
                        modifier = Modifier.size(24.dp),
                    )
                }

                IconButton(onClick = {
                    controller?.seekTo(0)
                    viewModel.skipPrevious()
                }) {
                    Icon(
                        imageVector = TwIcons.SkipPrevious,
                        contentDescription = stringResource(R.string.audio_previous_content_description),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(36.dp),
                    )
                }

                // Play/Pause button (64dp circle, primary color)
                IconButton(
                    onClick = viewModel::togglePlayPause,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                ) {
                    Icon(
                        imageVector = if (uiState.isPlaying) TwIcons.Pause else TwIcons.Play,
                        contentDescription = if (uiState.isPlaying) {
                            stringResource(R.string.audio_pause_content_description)
                        } else {
                            stringResource(R.string.audio_play_content_description)
                        },
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(32.dp),
                    )
                }

                IconButton(onClick = viewModel::skipNext) {
                    Icon(
                        imageVector = TwIcons.SkipNext,
                        contentDescription = stringResource(R.string.audio_next_content_description),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(36.dp),
                    )
                }

                IconButton(onClick = viewModel::cycleRepeatMode) {
                    Icon(
                        imageVector = when (uiState.repeatMode) {
                            RepeatMode.ONE -> Icons.Filled.RepeatOne
                            else -> Icons.Filled.Repeat
                        },
                        contentDescription = stringResource(R.string.audio_repeat_content_description),
                        tint = if (uiState.repeatMode != RepeatMode.OFF) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            TunnelWandTheme.extendedColors.textMedium
                        },
                        modifier = Modifier.size(24.dp),
                    )
                }
            }

            Spacer(Modifier.height(TwSpacing.xxxl))

            // Only Equalizer here for v1. The Playlist and Sleep Timer buttons
            // that used to sit alongside it had no destination and an empty
            // handler respectively — controls that look tappable and do
            // nothing. Re-add them with their screens, not before.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
            ) {
                IconButton(onClick = onNavigateToEqualizer) {
                    Icon(
                        imageVector = Icons.Filled.Equalizer,
                        contentDescription = stringResource(R.string.audio_equalizer_content_description),
                        tint = TunnelWandTheme.extendedColors.textMedium,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}

private fun formatTime(ms: Long): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(minutes, seconds)
}
