package com.tunnelwand.feature.player.presentation

import com.tunnelwand.core.domain.rule.SharedPath
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import android.content.ComponentName
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.tunnelwand.feature.player.AspectRatio as VmAspectRatio
import com.tunnelwand.core.designsystem.component.TwButton
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TwSpacing
import com.tunnelwand.core.ui.pip.VideoPipController
import com.tunnelwand.core.ui.rememberNotificationPermissionRequester
import com.tunnelwand.feature.player.PlaybackState
import com.tunnelwand.feature.player.PlayerViewModel
import com.tunnelwand.feature.player.R
import com.tunnelwand.feature.player.service.VideoPlaybackService
import androidx.compose.foundation.layout.Column
import com.tunnelwand.feature.player.presentation.component.CenterTransport
import com.tunnelwand.feature.player.presentation.component.ClipMakerPanel
import com.tunnelwand.feature.player.presentation.component.PlayerBottomBar
import com.tunnelwand.feature.player.presentation.component.PlayerErrorOverlay
import com.tunnelwand.feature.player.presentation.component.PlayerTopBar
import kotlinx.coroutines.delay

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(
    videoPath: String,
    onBack: () -> Unit,
    onSubtitles: () -> Unit,
    onPlaybackSettings: () -> Unit,
    onChapters: () -> Unit,
    onPlaylist: () -> Unit,
    onEqualizer: () -> Unit,
    onSleepTimer: () -> Unit,
    onBookmarks: () -> Unit,
    onInfo: () -> Unit,
    onShare: () -> Unit,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val currentPosition by viewModel.currentPosition.collectAsStateWithLifecycle()
    val duration by viewModel.duration.collectAsStateWithLifecycle()
    val videoInfo by viewModel.videoInfo.collectAsStateWithLifecycle()
    val isLocked by viewModel.isLocked.collectAsStateWithLifecycle()
    val controlsVisible by viewModel.controlsVisible.collectAsStateWithLifecycle()
    val showSkipIntro by viewModel.showSkipIntro.collectAsStateWithLifecycle()
    val streamUrl by viewModel.streamUrl.collectAsStateWithLifecycle()
    val streamHeaders by viewModel.streamHeaders.collectAsStateWithLifecycle()
    val isFavorite by viewModel.isFavorite.collectAsStateWithLifecycle()
    val downloadStatus by viewModel.downloadStatus.collectAsStateWithLifecycle()
    val watchTogetherStatus by viewModel.watchTogetherStatus.collectAsStateWithLifecycle()
    // Submenu screens (PlaybackSettings, etc.) mutate these — reflect them into the player.
    val playbackSpeed by viewModel.playbackSpeed.collectAsStateWithLifecycle()
    val aspectRatio by viewModel.aspectRatio.collectAsStateWithLifecycle()
    val clipState by viewModel.clipState.collectAsStateWithLifecycle()
    val playerError by viewModel.playerError.collectAsStateWithLifecycle()
    val retryTrigger by viewModel.retryTrigger.collectAsStateWithLifecycle()
    // PlayerView reference for live UI changes like aspect ratio resizeMode.
    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }
    val isPipMode = VideoPipController.isInPictureInPictureMode

    val context = LocalContext.current
    val activity = context.findActivity()
    // Notifications are only useful once a download exists to report on, so
    // this is requested contextually right when one actually starts instead
    // of upfront in onboarding's PermissionsScreen.
    val requestNotificationPermission = rememberNotificationPermissionRequester()

    // Surface download and other one-shot feedback.
    LaunchedEffect(Unit) {
        viewModel.userMessage.collect { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    // Playback lives in VideoPlaybackService so it survives leaving the screen
    // and gets a system "Now Playing" notification with transport controls,
    // lock-screen and headset handling — none of which an inline ExoPlayer got.
    // The screen drives that player through a MediaController.
    var controller by remember { mutableStateOf<MediaController?>(null) }

    DisposableEffect(context) {
        val token = SessionToken(context, ComponentName(context, VideoPlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener(
            { controller = runCatching { future.get() }.getOrNull() },
            ContextCompat.getMainExecutor(context),
        )
        onDispose {
            // Leaving the player stops video. Unlike audio, video that keeps
            // decoding after its screen is gone burns CPU/battery forever with
            // nothing to render to — an inline ExoPlayer used to be released
            // here, so this restores that behaviour now that the service owns
            // the player. Backgrounding the app (Home / PiP) does NOT dispose
            // this effect, so the notification still controls playback there,
            // which is the case the notification actually exists for.
            if (!VideoPipController.isInPictureInPictureMode) {
                runCatching { controller?.pause() }
            }
            // Release only the controller — the service outlives this screen.
            MediaController.releaseFuture(future)
            controller = null
        }
    }

    // Everything below needs a live player; show a spinner until it binds.
    // buildAsync() has no built-in timeout: if VideoPlaybackService crashes
    // or never starts, that future simply never completes and the user was
    // previously stuck on this spinner forever with no way out (the early
    // return meant nothing else — including a back button — ever mounted).
    // Time it out and offer a way back instead. A minimal top bar with a
    // working back button is mounted for the *entire* loading window, not
    // only once bound or only once timed out, so gesture/button back always
    // has something to act on.
    var controllerBindTimedOut by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(MEDIA_CONTROLLER_BIND_TIMEOUT_MS)
        if (controller == null) {
            controllerBindTimedOut = true
        }
    }

    val exoPlayer = controller
    if (exoPlayer == null) {
        Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim)) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (controllerBindTimedOut) {
                    PlayerBindTimeoutOverlay(onBack = onBack)
                } else {
                    CircularProgressIndicator(color = Color.White)
                }
            }
            LoadingTopBar(
                title = videoInfo?.name ?: SharedPath.name(videoPath),
                onBack = onBack,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }
        return
    }

    // The volume boost attaches to the service player's audio session. It is created
    // with the service, so it is available by the time the controller binds;
    // 0 (global output mix) is only a fallback.
    val audioSessionId = VideoPlaybackService.audioSessionId ?: 0

    // Volume (0..200%): 0..100 drives ExoPlayer's native volume, >100 adds a
    // VLC-style boost via LoudnessEnhancer bound to the same audio session.
    val volume by viewModel.volume.collectAsStateWithLifecycle()
    val volumeBoostController = remember(audioSessionId) {
        com.tunnelwand.feature.player.audio.VolumeBoostController(audioSessionId)
    }
    DisposableEffect(volumeBoostController) {
        onDispose { volumeBoostController.release() }
    }
    LaunchedEffect(exoPlayer, volumeBoostController, volume) {
        exoPlayer.volume = volume.coerceIn(0, 100) / 100f
        volumeBoostController.apply(volume)
    }

    // Keep screen on during playback
    DisposableEffect(Unit) {
        val window = activity?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Hide system bars (nav/status) for immersive playback; restore on leaving the screen.
    DisposableEffect(Unit) {
        val window = activity?.window
        val insetsController = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        insetsController?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsController?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            insetsController?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // Auto-enter PiP (on home-press) only while a video is actually playing —
    // not when paused, buffering, or sitting on a non-player screen.
    LaunchedEffect(activity, streamUrl, playbackState) {
        VideoPipController.setEnabled(
            activity,
            streamUrl.isNotBlank() && playbackState == PlaybackState.Playing,
        )
    }

    // When the PiP window is closed via its X button, stop playback and leave the
    // player so the video doesn't keep running in the background.
    DisposableEffect(Unit) {
        VideoPipController.onPipClosed = {
            exoPlayer.pause()
            onBack()
        }
        onDispose {
            VideoPipController.onPipClosed = null
            VideoPipController.clear(activity)
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                viewModel.reportPlayer(exoPlayer)
                if (playbackState == Player.STATE_ENDED) {
                    viewModel.saveProgress(exoPlayer)
                }
            }

            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                VideoPipController.setVideoSize(activity, videoSize.width, videoSize.height)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                viewModel.reportPlayer(exoPlayer)
            }

            // Corrupt/unsupported files (decode errors) and dropped network
            // streams both land here. Previously unhandled — the screen just
            // froze with no feedback. Map to a short user-facing message and
            // surface it as an in-player overlay via the ViewModel.
            override fun onPlayerError(error: PlaybackException) {
                val message = when (error.errorCode) {
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
                    PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
                    PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED,
                    PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                        -> context.getString(R.string.error_connection_lost)

                    PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                    PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
                    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                    PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
                    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                    PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
                    PlaybackException.ERROR_CODE_DECODING_FAILED,
                    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                        -> context.getString(R.string.error_corrupt_unsupported)

                    // Any other/unrecognized error code: still a dead stop for
                    // the user, so don't leave them with a bare "failed" and
                    // no next step — point at the two things actually worth
                    // trying.
                    else -> context.getString(R.string.error_playback_failed_generic)
                }
                viewModel.setPlayerError(message)
            }
        }
        exoPlayer.addListener(listener)
        // A still-loaded item raises no size event, and leaving the screen reset
        // the PiP ratio.
        exoPlayer.videoSize.let { VideoPipController.setVideoSize(activity, it.width, it.height) }
        onDispose {
            viewModel.saveProgress(exoPlayer)
            exoPlayer.removeListener(listener)
            // Do NOT release the player here — VideoPlaybackService owns it,
            // and releasing it would kill playback (and the notification) the
            // moment the screen leaves composition. The controller is released
            // by the binding DisposableEffect above.
        }
    }

    // retryTrigger is included so PlayerErrorOverlay's "Retry" button (via
    // viewModel.retryPlayback()) re-runs this effect even when streamUrl
    // itself hasn't changed.
    LaunchedEffect(streamUrl, exoPlayer, retryTrigger) {
        if (streamUrl.isBlank()) return@LaunchedEffect
        // Coming back from a sub-screen the player still holds this video at
        // the latest position, so reloading it would only lose that.
        val stillLoaded = viewModel.isLoaded(exoPlayer.currentMediaItem?.mediaId) &&
            exoPlayer.playbackState != Player.STATE_IDLE
        if (stillLoaded) {
            // The session kept going while we were away.
            viewModel.sessionPositionMs()?.let { exoPlayer.seekTo(it) }
            // A bookmark or chapter picked there wins.
            viewModel.takePendingSeek()?.let { exoPlayer.seekTo(it) }
            exoPlayer.playWhenReady = viewModel.sessionIsPlaying()
                ?: (viewModel.playbackState.value != PlaybackState.Paused)
        } else {
            // Drop whatever the previous screen left in the shared player.
            if (!viewModel.isLoaded(exoPlayer.currentMediaItem?.mediaId)) {
                exoPlayer.clearMediaItems()
            }
            val resumeMs = viewModel.prepareLoad(streamUrl)
            val startMs = viewModel.takePendingSeek() ?: resumeMs
            // The media id is how this screen recognises its own item: a
            // MediaController does not get the URI back from the session.
            val item = MediaItem.Builder().setUri(streamUrl).setMediaId(streamUrl).build()
            exoPlayer.setMediaItem(item, startMs)
            exoPlayer.prepare()
            exoPlayer.playWhenReady = viewModel.sessionIsPlaying() ?: true
        }
    }

    // Reflect playback-speed changes (PlaybackSettingsScreen, etc.) into ExoPlayer.
    LaunchedEffect(exoPlayer, playbackSpeed) {
        exoPlayer.playbackParameters = PlaybackParameters(playbackSpeed.coerceAtLeast(0.1f))
    }

    // Reflect aspect-ratio changes into the PlayerView resizeMode.
    LaunchedEffect(playerViewRef, aspectRatio) {
        playerViewRef?.resizeMode = when (aspectRatio) {
            VmAspectRatio.Fit -> AspectRatioFrameLayout.RESIZE_MODE_FIT
            VmAspectRatio.Fill -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            VmAspectRatio.Ratio16x9, VmAspectRatio.Ratio4x3 -> AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH
        }
    }

    // Surface the invite code after starting a session from the player, so the
    // host has something to share without leaving playback.
    LaunchedEffect(viewModel) {
        viewModel.watchTogetherInvite.collect { inviteCode ->
            Toast.makeText(
                context,
                context.getString(R.string.toast_watch_together_started, inviteCode),
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    // Apply Watch Together rate nudges. Media3's Sonic processor time-stretches
    // while preserving pitch, so a few percent is inaudible — and unlike a
    // seek this neither flushes the pipeline nor rebuffers.
    LaunchedEffect(exoPlayer) {
        viewModel.syncRateCommands.collect { rate ->
            exoPlayer.setPlaybackSpeed(rate)
        }
    }

    // Apply seeks pushed by a Watch Together session directly to ExoPlayer,
    // without echoing them back to the session as a local seek.
    LaunchedEffect(exoPlayer) {
        viewModel.syncSeekCommands.collect { positionMs ->
            exoPlayer.seekTo(positionMs.coerceAtLeast(0L))
        }
    }

    // Reflect VM-driven play/pause (e.g. from a remote action) into ExoPlayer.
    LaunchedEffect(exoPlayer, playbackState) {
        when (playbackState) {
            PlaybackState.Playing -> if (!exoPlayer.isPlaying) exoPlayer.play()
            PlaybackState.Paused -> if (exoPlayer.isPlaying) exoPlayer.pause()
            else -> Unit
        }
    }

    LaunchedEffect(exoPlayer) {
        while (true) {
            viewModel.reportPlayer(exoPlayer)
            delay(500L)
        }
    }

    LaunchedEffect(exoPlayer, streamUrl) {
        while (streamUrl.isNotBlank()) {
            delay(10_000L)
            if (exoPlayer.currentPosition > 0L) {
                viewModel.saveProgress(exoPlayer)
            }
        }
    }

    val isPlaying = playbackState == PlaybackState.Playing

    // Whether any of PlayerTopBar's dropdowns (volume / speed / overflow ⋮)
    // is currently open. The auto-hide timer below must not fire while one
    // is open — otherwise the top bar (and the popup it's hosting) fades out
    // mid-interaction and an in-flight tap on a menu item can fall through
    // to the player surface underneath (e.g. landing on the center
    // Play/Pause hit target instead of navigating). See PlayerTopBar's
    // anyMenuExpanded plumbing.
    var anyMenuExpanded by remember { mutableStateOf(false) }

    // Auto-hide the controls after a few seconds of inactivity, like other
    // video players. Hides regardless of play/pause/ended state. Re-runs (and
    // resets the timer) whenever the controls are shown, playback state
    // changes, the lock state changes, or a dropdown opens/closes — closing
    // a menu gives the user a fresh 5s window instead of the bar vanishing
    // out from under them mid-decision.
    LaunchedEffect(controlsVisible, isPlaying, isLocked, anyMenuExpanded) {
        if (controlsVisible && !isLocked && !anyMenuExpanded) {
            delay(5_000L)
            viewModel.setControlsVisible(false)
        }
    }

    // Re-show the controls whenever we come back to the player — e.g. after
    // Subtitles / Chapters / Playback settings. The 5s auto-hide above fires
    // while the sub-screen is up, so without this you return to a bare video
    // with no visible affordance and have to tap blindly to get it back.
    // LocalLifecycleOwner here is this destination's NavBackStackEntry, so
    // ON_RESUME fires on nav-back (the Activity itself never paused).
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.setControlsVisible(true)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Until our own item is in the player there is nothing to control, and a
    // play or seek would tell a session we are at 0.
    val onPlayPause = onPlayPause@{
        if (!viewModel.isLoaded(exoPlayer.currentMediaItem?.mediaId)) return@onPlayPause
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
            viewModel.pause()
        } else {
            // If playback has reached the end, restart from the beginning.
            if (exoPlayer.playbackState == Player.STATE_ENDED) {
                exoPlayer.seekTo(0L)
                viewModel.seekTo(0L)
            }
            exoPlayer.play()
            viewModel.play()
        }
    }
    val onSeek: (Long) -> Unit = onSeek@{ positionMs ->
        if (!viewModel.isLoaded(exoPlayer.currentMediaItem?.mediaId)) return@onSeek
        val boundedPosition = positionMs.coerceAtLeast(0L)
        exoPlayer.seekTo(boundedPosition)
        viewModel.seekTo(boundedPosition)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim)
            // Tagged so e2e flows can reveal the auto-hidden controls the way a
            // user does — tapping the surface. When the controls are hidden
            // there is no other selectable node on screen, and coordinate taps
            // are not device-independent.
            .testTag("player-surface")
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                if (!isLocked && !isPipMode) {
                    viewModel.toggleControlsVisibility()
                }
            },
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            if (streamUrl.isBlank()) {
                CircularProgressIndicator(color = Color.White)
            } else {
                AndroidView(
                    factory = { playerContext ->
                        PlayerView(playerContext).apply {
                            player = exoPlayer
                            useController = false
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            playerViewRef = this
                        }
                    },
                    update = { playerView ->
                        if (playerView.player !== exoPlayer) {
                            playerView.player = exoPlayer
                        }
                        playerViewRef = playerView
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // Netflix-style centered transport: huge play/pause + ±10s
            AnimatedVisibility(
                visible = controlsVisible && !isLocked && !isPipMode,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                CenterTransport(
                    isPlaying = isPlaying,
                    onPlayPause = onPlayPause,
                    onRewind = { onSeek(currentPosition - 10_000L) },
                    onForward = { onSeek(currentPosition + 10_000L) },
                )
            }
        }

        // Overlays (only when not locked)
        AnimatedVisibility(
            visible = controlsVisible && !isLocked && !isPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top overlay bar
                PlayerTopBar(
                    title = videoInfo?.name ?: SharedPath.name(videoPath),
                    isFavorite = isFavorite,
                    isLocked = isLocked,
                    playbackSpeed = playbackSpeed,
                    volumePercent = volume,
                    onVolumeChange = { viewModel.setVolume(it) },
                    onBack = onBack,
                    onToggleLock = { viewModel.toggleLock() },
                    onScreenshot = {
                        takeScreenshot(activity?.window, playerViewRef, context)
                    },
                    onCrop = { viewModel.enterClipMode() },
                    onSpeedChange = { viewModel.setPlaybackSpeed(it) },
                    onSubtitles = onSubtitles,
                    onAudioTrack = onSubtitles, // shares the SubtitlesAudioScreen
                    onPlaybackSettings = onPlaybackSettings,
                    onChapters = onChapters,
                    onPlaylist = onPlaylist,
                    onBookmarks = onBookmarks,
                    onEqualizer = onEqualizer,
                    onSleepTimer = onSleepTimer,
                    onInfo = onInfo,
                    onShare = onShare,
                    onPiP = {
                        activity?.let(VideoPipController::enter)
                        viewModel.togglePiP()
                    },
                    onFavorite = { viewModel.toggleFavorite() },
                    onAspectRatioCycle = {
                        viewModel.setAspectRatio(nextAspectRatio(aspectRatio))
                    },
                    onDownload = {
                        requestNotificationPermission()
                        viewModel.startDownload()
                    },
                    downloadStatus = downloadStatus,
                    onWatchTogether = { viewModel.startWatchTogether() },
                    watchTogetherStatus = watchTogetherStatus,
                    modifier = Modifier.align(Alignment.TopCenter),
                    onAnyMenuExpandedChange = { anyMenuExpanded = it },
                )

                // Bottom: optional Clip Maker panel + thin scrub bar (no icon row)
                Column(modifier = Modifier.align(Alignment.BottomCenter)) {
                    if (clipState.active) {
                        ClipMakerPanel(
                            state = clipState,
                            currentPositionMs = currentPosition,
                            durationMs = duration,
                            onMarkStart = { viewModel.markClipStart() },
                            onMarkEnd = { viewModel.markClipEnd() },
                            onRangeChange = { startMs, endMs -> viewModel.setClipRange(startMs, endMs) },
                            onSave = { viewModel.saveClip() },
                            onCancel = { viewModel.exitClipMode() },
                            onDismissError = { viewModel.dismissClipError() },
                        )
                    }
                    PlayerBottomBar(
                        currentPositionMs = currentPosition,
                        durationMs = duration,
                        onSeek = onSeek,
                    )
                }
            }
        }

        if (!isPipMode) {
            // Lock button (always visible on left side)
            IconButton(
                onClick = { viewModel.toggleLock() },
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = TwSpacing.md)
                    .size(48.dp)
                    .background(
                        color = if (isLocked) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.scrim.copy(alpha = 0.5f)
                        },
                        shape = CircleShape,
                    ),
            ) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = stringResource(if (isLocked) R.string.action_unlock else R.string.action_lock),
                    tint = if (isLocked) MaterialTheme.colorScheme.onPrimary else Color.White,
                    modifier = Modifier.size(24.dp),
                )
            }
        }

        // Skip intro chip
        AnimatedVisibility(
            visible = showSkipIntro && controlsVisible && !isLocked && !isPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(
                    end = TwSpacing.md,
                    bottom = 200.dp, // above controls
                ),
        ) {
            Surface(
                onClick = { viewModel.skipIntro() },
                shape = RoundedCornerShape(20.dp),
                color = Color.White,
            ) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = TwSpacing.md,
                        vertical = TwSpacing.xs,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(TwSpacing.xs),
                ) {
                    Text(
                        text = stringResource(R.string.label_skip_intro),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.scrim,
                    )
                    Icon(
                        imageVector = Icons.Filled.Forward10,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.scrim,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        // Playback-error overlay (corrupt file / dropped stream). Topmost so
        // it stays visible regardless of controls/lock state; the player
        // surface underneath stays mounted so the user isn't stuck waiting
        // on a screen transition to recover.
        AnimatedVisibility(
            visible = playerError != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            playerError?.let { message ->
                PlayerErrorOverlay(
                    message = message,
                    onRetry = { viewModel.retryPlayback() },
                    onDismiss = onBack,
                )
            }
        }
    }
}

private fun PlayerViewModel.reportPlayer(player: Player) {
    val state = player.playbackState
    syncPlayback(
        mediaId = player.currentMediaItem?.mediaId,
        positionMs = player.currentPosition,
        durationMs = player.duration.takeIf { it > 0L } ?: 0L,
        isPlaying = player.isPlaying,
        isBuffering = state == Player.STATE_BUFFERING,
        isReady = state == Player.STATE_READY || state == Player.STATE_ENDED,
    )
}

private fun PlayerViewModel.saveProgress(player: Player) {
    updateProgress(
        mediaId = player.currentMediaItem?.mediaId,
        positionMs = player.currentPosition,
        durationMs = player.duration.takeIf { it > 0L } ?: 0L,
        isCompleted = player.playbackState == Player.STATE_ENDED,
    )
}

/** How long to wait for MediaController.Builder(...).buildAsync() before
 *  giving up on it and showing [PlayerBindTimeoutOverlay] instead of
 *  spinning indefinitely. */
private const val MEDIA_CONTROLLER_BIND_TIMEOUT_MS = 12_000L

/**
 * Minimal top bar shown only while VideoPlayerScreen is waiting for its
 * MediaController to bind (or has given up waiting). Unlike [PlayerTopBar]
 * this needs none of the exoPlayer-backed transport controls — there's no
 * player yet — just a way back, since without it the loading spinner used
 * to strand the user with no on-screen back affordance.
 */
@Composable
private fun LoadingTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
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
        horizontalArrangement = Arrangement.spacedBy(TwSpacing.sm),
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = TwIcons.Back,
                contentDescription = stringResource(R.string.action_back),
                tint = Color.White,
                modifier = Modifier.size(26.dp),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Shown in place of the spinner once MediaController binding has taken
 * longer than [MEDIA_CONTROLLER_BIND_TIMEOUT_MS] — e.g. VideoPlaybackService
 * crashed or failed to start. There's nothing meaningful to retry from here
 * (retrying would just re-run the same buildAsync() call that already
 * hung), so the only action offered is leaving the player.
 */
@Composable
private fun PlayerBindTimeoutOverlay(onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .widthIn(max = 320.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.85f))
            .padding(TwSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = TwIcons.Error,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(40.dp),
        )
        Spacer(Modifier.height(TwSpacing.sm))
        Text(
            text = stringResource(R.string.error_couldnt_start_playback),
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(TwSpacing.xxxs))
        Text(
            text = stringResource(R.string.error_taking_longer_than_expected),
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.8f),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(TwSpacing.md))
        TwButton(text = stringResource(R.string.action_go_back), onClick = onBack)
    }
}

private fun Context.findActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

private fun nextAspectRatio(current: VmAspectRatio): VmAspectRatio = when (current) {
    VmAspectRatio.Fit -> VmAspectRatio.Fill
    VmAspectRatio.Fill -> VmAspectRatio.Ratio16x9
    VmAspectRatio.Ratio16x9 -> VmAspectRatio.Ratio4x3
    VmAspectRatio.Ratio4x3 -> VmAspectRatio.Fit
}

/**
 * Captures the current video frame from [playerView] using PixelCopy and writes
 * it to MediaStore Pictures/TunnelWand. Shows a Toast on success/failure.
 */
private fun takeScreenshot(
    window: android.view.Window?,
    playerView: PlayerView?,
    context: Context,
) {
    if (window == null || playerView == null) {
        android.widget.Toast.makeText(
            context,
            context.getString(R.string.toast_screenshot_not_available),
            android.widget.Toast.LENGTH_SHORT,
        ).show()
        return
    }
    val width = playerView.width
    val height = playerView.height
    if (width <= 0 || height <= 0) {
        android.widget.Toast.makeText(
            context,
            context.getString(R.string.toast_player_not_ready),
            android.widget.Toast.LENGTH_SHORT,
        ).show()
        return
    }
    val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
    val location = IntArray(2)
    playerView.getLocationInWindow(location)
    val srcRect = android.graphics.Rect(
        location[0],
        location[1],
        location[0] + width,
        location[1] + height,
    )
    android.view.PixelCopy.request(
        window,
        srcRect,
        bitmap,
        { result ->
            if (result == android.view.PixelCopy.SUCCESS) {
                saveScreenshotToGallery(context, bitmap)
            } else {
                android.widget.Toast.makeText(
                    context,
                    context.getString(R.string.toast_screenshot_failed),
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
        },
        android.os.Handler(android.os.Looper.getMainLooper()),
    )
}

private fun saveScreenshotToGallery(context: Context, bitmap: android.graphics.Bitmap) {
    val filename = "tunnelwand_${System.currentTimeMillis()}.png"
    val values = android.content.ContentValues().apply {
        put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, filename)
        put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png")
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/TunnelWand")
        }
    }
    val resolver = context.contentResolver
    val uri = resolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
    if (uri == null) {
        android.widget.Toast.makeText(
            context,
            context.getString(R.string.toast_couldnt_save_screenshot),
            android.widget.Toast.LENGTH_SHORT,
        ).show()
        return
    }
    try {
        resolver.openOutputStream(uri)?.use { os ->
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, os)
        }
        android.widget.Toast.makeText(
            context,
            context.getString(R.string.toast_screenshot_saved),
            android.widget.Toast.LENGTH_SHORT,
        ).show()
    } catch (e: Exception) {
        android.widget.Toast.makeText(
            context,
            context.getString(R.string.toast_save_failed, e.message.orEmpty()),
            android.widget.Toast.LENGTH_SHORT,
        ).show()
    }
}
