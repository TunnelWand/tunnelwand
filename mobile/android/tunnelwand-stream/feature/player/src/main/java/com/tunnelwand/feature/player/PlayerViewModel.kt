package com.tunnelwand.feature.player

import com.tunnelwand.core.domain.rule.SharedPath
import com.tunnelwand.core.domain.port.DeviceIdProvider
import com.tunnelwand.core.domain.rule.DriftCorrector
import com.tunnelwand.core.common.launchCatching
import kotlin.coroutines.cancellation.CancellationException
import com.tunnelwand.core.common.runCatchingCancellable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.BookmarksRepository
import com.tunnelwand.core.domain.port.ClipsRepository
import com.tunnelwand.core.domain.port.DownloadsRepository
import com.tunnelwand.core.domain.port.SettingsRepository
import com.tunnelwand.core.domain.port.VideoRepository
import com.tunnelwand.core.model.Bookmark
import com.tunnelwand.core.model.Chapter
import com.tunnelwand.core.model.Subtitle
import com.tunnelwand.core.model.Video
import com.tunnelwand.core.domain.port.PlaybackSync
import com.tunnelwand.core.domain.port.SessionTokens
import com.tunnelwand.core.domain.port.WatchRoomRepository
import com.tunnelwand.core.domain.port.authorizationHeaders
import com.tunnelwand.core.domain.rule.ClipRangeProblem
import com.tunnelwand.core.domain.rule.MIN_CLIP_DURATION_MS
import com.tunnelwand.core.domain.rule.SessionAnchor
import com.tunnelwand.core.domain.rule.clampClipRange
import com.tunnelwand.core.domain.rule.clipRangeProblem
import com.tunnelwand.core.domain.rule.defaultClipEnd
import com.tunnelwand.core.domain.rule.isFinished
import com.tunnelwand.core.domain.rule.sessionPositionOr
import com.tunnelwand.core.domain.usecase.ResolvePlaybackSourceUseCase
import com.tunnelwand.core.domain.usecase.ResolveStartPositionUseCase
import com.tunnelwand.core.model.DownloadEnqueueResult
import com.tunnelwand.core.model.SyncPlaybackEvent
import com.tunnelwand.core.model.SyncSessionState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlin.math.abs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

// ── Playback state ─────────────────────────────────────────────────────────

enum class PlaybackState { Idle, Playing, Paused, Buffering }

enum class AspectRatio(val label: String) {
    Fit("Fit"), Fill("Fill"), Ratio16x9("16:9"), Ratio4x3("4:3")
}

data class AudioTrack(
    val index: Int,
    val label: String,
    val language: String,
    val channelLayout: String,
)

data class EqualizerState(
    val enabled: Boolean = false,
    val preset: String = "Flat",
    val bands: Map<String, Float> = mapOf(
        "60Hz" to 0f,
        "230Hz" to 0f,
        "910Hz" to 0f,
        "3.6kHz" to 0f,
        "14kHz" to 0f,
    ),
    val bassBoost: Float = 0f,
    val virtualizer: Float = 0f,
)

data class SleepTimerState(
    val isActive: Boolean = false,
    val remainingMs: Long = 0L,
    val totalMs: Long = 0L,
)

data class SubtitleAppearance(
    val fontSize: Float = 16f,
    val backgroundOpacity: Float = 0.5f,
)

/**
 * In-player clip-maker state. When [active] is true the player overlays a
 * trim panel. [startMs] and [endMs] are nullable until the user explicitly
 * marks them; the UI defaults the markers to the current playback position
 * the first time they're tapped.
 */
data class ClipMakerState(
    val active: Boolean = false,
    val startMs: Long? = null,
    val endMs: Long? = null,
    val isSaving: Boolean = false,
    val savedClipId: Long? = null,
    val errorMessage: String? = null,
)

// ── ViewModel ──────────────────────────────────────────────────────────────

@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val videoRepository: VideoRepository,
    private val clipsRepository: ClipsRepository,
    private val downloadsRepository: DownloadsRepository,
    private val bookmarksRepository: BookmarksRepository,
    private val settingsRepository: SettingsRepository,
    private val sessionTokens: SessionTokens,
    private val playbackSync: PlaybackSync,
    private val watchRooms: WatchRoomRepository,
    private val resolvePlaybackSource: ResolvePlaybackSourceUseCase,
    private val resolveSavedStartPosition: ResolveStartPositionUseCase,
    private val deviceIdProvider: DeviceIdProvider,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val videoPath: String = savedStateHandle["videoPath"] ?: ""
    private val requestedStartMs: Long = savedStateHandle["startPositionMs"] ?: 0L

    /**
     * The session this player is bound to: the one it was opened from, or one
     * started here via [startWatchTogether]. Null when not watching together.
     */
    private var activeSessionId: String? =
        savedStateHandle["watchTogetherSessionId"] ?: playbackSync.activeSessionId

    // Video info
    private val _videoInfo = MutableStateFlow<Video?>(null)
    val videoInfo: StateFlow<Video?> = _videoInfo.asStateFlow()

    private val _streamUrl = MutableStateFlow("")
    val streamUrl: StateFlow<String> = _streamUrl.asStateFlow()

    private val _streamHeaders = MutableStateFlow<Map<String, String>>(emptyMap())
    val streamHeaders: StateFlow<Map<String, String>> = _streamHeaders.asStateFlow()

    // Playback
    private val _playbackState = MutableStateFlow(PlaybackState.Idle)
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    private val _currentPosition = MutableStateFlow(0L)
    val currentPosition: StateFlow<Long> = _currentPosition.asStateFlow()

    private val _duration = MutableStateFlow(0L)
    val duration: StateFlow<Long> = _duration.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    // Volume as a percentage. 0..100 maps to ExoPlayer's native 0..1 volume;
    // 101..MAX_VOLUME_PERCENT is a VLC-style boost applied via LoudnessEnhancer.
    private val _volume = MutableStateFlow(100)
    val volume: StateFlow<Int> = _volume.asStateFlow()

    private val _aspectRatio = MutableStateFlow(AspectRatio.Fit)
    val aspectRatio: StateFlow<AspectRatio> = _aspectRatio.asStateFlow()

    private val _isLocked = MutableStateFlow(false)
    val isLocked: StateFlow<Boolean> = _isLocked.asStateFlow()

    private val _controlsVisible = MutableStateFlow(true)
    val controlsVisible: StateFlow<Boolean> = _controlsVisible.asStateFlow()

    // Auto-play / remember position
    private val _autoPlayNext = MutableStateFlow(true)
    val autoPlayNext: StateFlow<Boolean> = _autoPlayNext.asStateFlow()

    private val _rememberPosition = MutableStateFlow(true)
    val rememberPosition: StateFlow<Boolean> = _rememberPosition.asStateFlow()

    private val _hardwareDecoding = MutableStateFlow(true)
    val hardwareDecoding: StateFlow<Boolean> = _hardwareDecoding.asStateFlow()

    // Subtitles & Audio
    private val _subtitles = MutableStateFlow<List<Subtitle>>(emptyList())
    val subtitles: StateFlow<List<Subtitle>> = _subtitles.asStateFlow()

    private val _selectedSubtitleIndex = MutableStateFlow(-1) // -1 = Off
    val selectedSubtitleIndex: StateFlow<Int> = _selectedSubtitleIndex.asStateFlow()

    private val _subtitleAppearance = MutableStateFlow(SubtitleAppearance())
    val subtitleAppearance: StateFlow<SubtitleAppearance> = _subtitleAppearance.asStateFlow()

    private val _audioTracks = MutableStateFlow<List<AudioTrack>>(emptyList())
    val audioTracks: StateFlow<List<AudioTrack>> = _audioTracks.asStateFlow()

    private val _selectedAudioTrack = MutableStateFlow(0)
    val selectedAudioTrack: StateFlow<Int> = _selectedAudioTrack.asStateFlow()

    // Chapters
    private val _chapters = MutableStateFlow<List<Chapter>>(emptyList())
    val chapters: StateFlow<List<Chapter>> = _chapters.asStateFlow()

    // Playlist queue
    private val _playlistQueue = MutableStateFlow<List<Video>>(emptyList())
    val playlistQueue: StateFlow<List<Video>> = _playlistQueue.asStateFlow()

    private val _currentQueueIndex = MutableStateFlow(0)
    val currentQueueIndex: StateFlow<Int> = _currentQueueIndex.asStateFlow()

    private val _shuffleEnabled = MutableStateFlow(false)
    val shuffleEnabled: StateFlow<Boolean> = _shuffleEnabled.asStateFlow()

    private val _repeatEnabled = MutableStateFlow(false)
    val repeatEnabled: StateFlow<Boolean> = _repeatEnabled.asStateFlow()

    // Bookmarks — persisted in Room, observed live.
    val bookmarks: StateFlow<List<Bookmark>> = bookmarksRepository.observeAllBookmarks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _isFavorite = MutableStateFlow(false)
    val isFavorite: StateFlow<Boolean> = _isFavorite.asStateFlow()

    // Offline download status for the current video (null = not downloaded).
    val downloadStatus: StateFlow<String?> = downloadsRepository.observeDownloads()
        .map { downloads -> downloads.firstOrNull { it.videoPath == videoPath }?.status }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // One-shot user feedback (shown as a toast).
    private val _userMessage = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val userMessage: SharedFlow<String> = _userMessage.asSharedFlow()

    // Sleep timer
    private val _sleepTimerState = MutableStateFlow(SleepTimerState())
    val sleepTimerState: StateFlow<SleepTimerState> = _sleepTimerState.asStateFlow()

    private var sleepTimerJob: Job? = null

    // PiP
    private val _isPipMode = MutableStateFlow(false)
    val isPipMode: StateFlow<Boolean> = _isPipMode.asStateFlow()

    // Skip intro
    private val _showSkipIntro = MutableStateFlow(false)
    val showSkipIntro: StateFlow<Boolean> = _showSkipIntro.asStateFlow()

    // ── In-player Clip Maker ───────────────────────────────────────────────

    private val _clipState = MutableStateFlow(ClipMakerState())
    val clipState: StateFlow<ClipMakerState> = _clipState.asStateFlow()

    // ── Player error (decode failure / dropped stream) ─────────────────────
    // Mirrors ClipMakerState.errorMessage: nullable message + dismiss function.
    // Set by VideoPlayerScreen's Player.Listener.onPlayerError; cleared on
    // dismiss or retry.

    private val _playerError = MutableStateFlow<String?>(null)
    val playerError: StateFlow<String?> = _playerError.asStateFlow()

    // Bumped by retryPlayback() to force VideoPlayerScreen's media-load
    // LaunchedEffect to re-run setMediaItem()/prepare() even when streamUrl
    // itself hasn't changed (same URL, just retrying after a failure).
    private val _retryTrigger = MutableStateFlow(0)
    val retryTrigger: StateFlow<Int> = _retryTrigger.asStateFlow()

    init {
        loadVideoInfo()
        loadStreamUrl()
        loadFavoriteState()
        activeSessionId?.let(::connectWatchTogether)
    }

    // ── Video loading ──────────────────────────────────────────────────────

    private fun loadVideoInfo() {
        viewModelScope.launch {
            // Fully offline playback (a completed download played with no active
            // server) has nothing to query — go straight to the fallback. This
            // mirrors the same check in loadStreamUrl(). Any other videoPath
            // (including the common case: an absolute path into a paired
            // desktop's library, which doubles as the video's id for
            // GET /api/v1/videos/{id}) should still hit the server so duration,
            // subtitles, and chapters get populated instead of staying empty.
            val localUri = runCatchingCancellable { downloadsRepository.completedLocalPath(videoPath) }.getOrNull()
            if (localUri != null) {
                setFallbackVideoInfo()
                return@launch
            }

            val result = videoRepository.getVideoInfo(videoPath)
            if (result is Result.Success) {
                val video = result.data
                _videoInfo.value = video
                _duration.value = video.duration
                _subtitles.value = video.subtitles
                _chapters.value = video.chapters
                // Simulate playlist with single video for now
                if (_playlistQueue.value.isEmpty()) {
                    _playlistQueue.value = listOf(video)
                }
            } else {
                setFallbackVideoInfo()
            }
        }
    }

    private fun loadStreamUrl() {
        viewModelScope.launch {
            if (videoPath.startsWith("http://") || videoPath.startsWith("https://")) {
                _streamUrl.value = videoPath
                _streamHeaders.value = sessionTokens.authorizationHeaders()
                return@launch
            }

            val source = resolvePlaybackSource(videoPath)
            if (source == null) {
                setPlayerError("Couldn't load this video.")
                return@launch
            }
            _streamUrl.value = source.url
            _streamHeaders.value = source.headers
        }
    }

    private fun setFallbackVideoInfo() {
        val video = Video(
            path = videoPath,
            name = SharedPath.name(videoPath).ifBlank { "Video" },
        )
        _videoInfo.value = video
        if (_playlistQueue.value.isEmpty()) {
            _playlistQueue.value = listOf(video)
        }
    }

    private fun loadFavoriteState() {
        viewModelScope.launch {
            when (val result = videoRepository.isFavorite(videoPath)) {
                is Result.Success -> _isFavorite.value = result.data
                else -> Unit
            }
        }
    }

    // ── Resume ─────────────────────────────────────────────────────────────

    private val loadedMedia = LoadedMedia()

    /** Latest session state for this video; null until one carries playback. */
    private var sessionAnchor: SessionAnchor? = null

    /** Completes once the session has said whether it dictates a position. */
    private val sessionAnswered = CompletableDeferred<Unit>().apply {
        if (activeSessionId == null) complete(Unit)
    }

    /** Whether the service player's current item is the one this screen loaded. */
    fun isLoaded(mediaId: String?): Boolean = loadedMedia.owns(mediaId)

    /** Where the session is right now, or null when not following one. */
    fun sessionPositionMs(): Long? = sessionAnchor?.positionAt(System.currentTimeMillis())

    fun sessionIsPlaying(): Boolean? = sessionAnchor?.isPlaying

    /**
     * Resolves where to start [mediaId] and claims it. The first load resumes
     * from the session or saved progress; later ones (retry, a recreated
     * player) keep the latest position. Writes nothing to the session, which
     * would drag everyone else to this device's resume point.
     */
    suspend fun prepareLoad(mediaId: String): Long {
        if (activeSessionId != null) {
            withTimeoutOrNull(SESSION_ANSWER_TIMEOUT_MS) { sessionAnswered.await() }
        }
        val position = sessionPositionOr(::sessionPositionMs) {
            if (loadedMedia.hasPlayed) {
                _currentPosition.value
            } else {
                resolveSavedStartPosition(videoPath, requestedStartMs)
            }
        }
        // The lookups above swallow cancellation; a screen that has gone away
        // must not claim the player.
        currentCoroutineContext().ensureActive()
        loadedMedia.load(mediaId)
        _currentPosition.value = position
        return position
    }

    // ── Playback controls ──────────────────────────────────────────────────

    fun play() {
        _playbackState.value = PlaybackState.Playing
        broadcastSync { sessionId ->
            playbackSync.sendPlay(sessionId, _currentPosition.value)
        }
    }

    fun pause() {
        _playbackState.value = PlaybackState.Paused
        broadcastSync { sessionId ->
            playbackSync.sendPause(sessionId, _currentPosition.value)
        }
    }

    fun togglePlayPause() {
        if (_playbackState.value == PlaybackState.Playing) pause() else play()
    }

    fun seekTo(positionMs: Long) {
        val bounded = positionMs.coerceIn(0L, _duration.value)
        _currentPosition.value = bounded
        broadcastSync { sessionId -> playbackSync.sendSeek(sessionId, bounded) }
    }

    private var pendingSeekMs: Long? = null

    /**
     * A seek chosen on a player sub-screen. No player is on screen to apply it,
     * so VideoPlayerScreen takes it with [takePendingSeek] when it returns.
     */
    fun jumpTo(positionMs: Long) {
        seekTo(positionMs)
        pendingSeekMs = _currentPosition.value
    }

    fun takePendingSeek(): Long? = pendingSeekMs.also { pendingSeekMs = null }

    fun seekForward(ms: Long = 10_000L) {
        seekTo(_currentPosition.value + ms)
    }

    fun seekBackward(ms: Long = 10_000L) {
        seekTo(_currentPosition.value - ms)
    }

    /** Player truth for [mediaId]; ignored unless this screen loaded it. */
    fun syncPlayback(
        mediaId: String?,
        positionMs: Long,
        durationMs: Long,
        isPlaying: Boolean,
        isBuffering: Boolean,
        isReady: Boolean,
    ) {
        if (!loadedMedia.owns(mediaId)) return
        if (isReady) loadedMedia.markReady(mediaId)
        _currentPosition.value = positionMs.coerceAtLeast(0L)
        if (durationMs > 0L) {
            _duration.value = durationMs
        }
        _playbackState.value = when {
            isBuffering -> PlaybackState.Buffering
            isPlaying -> PlaybackState.Playing
            else -> PlaybackState.Paused
        }
        seedSessionIfNeeded(isPlaying, positionMs)
        steerTowardsGroup(positionMs, isPlaying, isBuffering)
    }

    // ── Watch Together sync ────────────────────────────────────────────────

    /** Remote-driven seeks the player screen must apply to ExoPlayer. */
    private val _syncSeekCommands = MutableSharedFlow<Long>(extraBufferCapacity = 4)
    val syncSeekCommands = _syncSeekCommands.asSharedFlow()

    /** Playback-rate nudges the player screen must apply to ExoPlayer. */
    private val _syncRateCommands = MutableSharedFlow<Float>(extraBufferCapacity = 4)
    val syncRateCommands = _syncRateCommands.asSharedFlow()

    private val _isSyncConnected = MutableStateFlow(false)
    val isSyncConnected: StateFlow<Boolean> = _isSyncConnected.asStateFlow()

    /** Human-readable session state for the player menu; null when not in a session. */
    private val _watchTogetherStatus = MutableStateFlow<String?>(null)
    val watchTogetherStatus: StateFlow<String?> = _watchTogetherStatus.asStateFlow()

    /** Emits the invite code after starting a session from the player. */
    private val _watchTogetherInvite = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val watchTogetherInvite = _watchTogetherInvite.asSharedFlow()

    /**
     * Starts a Watch Together session built around the video already open,
     * so the session can never point at something stale.
     */
    fun startWatchTogether(hostOnlyControl: Boolean = false) {
        if (videoPath.isBlank() || activeSessionId != null) return
        viewModelScope.launch {
            when (
                val result = watchRooms.createRoom(
                    videoPath = videoPath,
                    hostOnlyControl = hostOnlyControl,
                )
            ) {
                is Result.Success -> {
                    activeSessionId = result.data.id
                    _watchTogetherInvite.tryEmit(result.data.inviteCode)
                    connectWatchTogether(result.data.id)
                    // Publish where we already are so joiners start in sync.
                    playbackSync.sendSeek(result.data.id, _currentPosition.value)
                }
                is Result.Error -> _watchTogetherStatus.value = null
                Result.Loading -> Unit
            }
        }
    }

    // Suppresses re-broadcasting a change that came from the session itself.
    private var isApplyingRemoteUpdate = false

    // One repoint attempt per player instance, so a non-host (who gets a 403)
    // doesn't retry on every SessionUpdate.
    private var hasRepointedSessionVideo = false

    // Set when the session has no playback state yet ("live"). Cleared once
    // ExoPlayer reports a real state and we seed the session from it.
    private var needsInitialPublish = false

    /**
     * Seeds a session that has no playback state yet from ExoPlayer's actual
     * state, so joiners land where the first viewer really is. Called from
     * [syncPlayback], which carries player truth rather than an assumption.
     */
    private fun seedSessionIfNeeded(isPlaying: Boolean, positionMs: Long) {
        if (!needsInitialPublish) return
        val sessionId = activeSessionId ?: return
        // Wait for the player to actually be underway; a not-yet-started
        // player would seed a bogus "paused at 0".
        if (!isPlaying) return
        needsInitialPublish = false
        playbackSync.sendPlay(sessionId, positionMs)
    }

    /** Points the session at the video this player has open (host-only server-side). */
    private fun repointSessionVideo(sessionId: String) {
        viewModelScope.launch {
            val result = watchRooms.setRoomVideo(sessionId, videoPath)
            if (result is Result.Error) sessionAnswered.complete(Unit)
        }
    }

    private fun broadcastSync(send: (String) -> Unit) {
        val sessionId = activeSessionId ?: return
        if (isApplyingRemoteUpdate) return
        driftCorrector.holdOff(System.currentTimeMillis())
        send(sessionId)
    }

    // ── Drift correction ───────────────────────────────────────────────────

    private val driftCorrector = DriftCorrector()
    private var isClockSynced = false

    /**
     * Called from [syncPlayback], which carries ExoPlayer's real state —
     * measuring anywhere else measures an assumption.
     */
    private fun steerTowardsGroup(positionMs: Long, isPlaying: Boolean, isBuffering: Boolean) {
        val sessionId = activeSessionId ?: return
        val correction = driftCorrector.tick(
            positionMs = positionMs,
            isPlaying = isPlaying,
            isBuffering = isBuffering,
            nowMs = System.currentTimeMillis(),
            serverNowMs = if (isClockSynced) playbackSync.serverNowMs() else null,
        )
        correction.rate?.let { _syncRateCommands.tryEmit(it) }
        correction.seekToMs?.let { _syncSeekCommands.tryEmit(it) }
        if (correction.report) {
            playbackSync.sendSyncCheck(sessionId, positionMs, playbackSync.rttMs.toInt())
        }
    }

    private fun connectWatchTogether(sessionId: String) {
        viewModelScope.launch {
            playbackSync.connect(sessionId).collect { event ->
                when (event) {
                    is SyncPlaybackEvent.Connected -> {
                        _isSyncConnected.value = true
                        _watchTogetherStatus.value = "connected"
                    }
                    is SyncPlaybackEvent.ClockSynced -> isClockSynced = true
                    is SyncPlaybackEvent.Rejected -> Unit
                    is SyncPlaybackEvent.Disconnected -> {
                        _isSyncConnected.value = false
                        _watchTogetherStatus.value = "disconnected"
                        // A dead session cannot say where it is any more.
                        sessionAnchor = null
                        driftCorrector.clear()
                        sessionAnswered.complete(Unit)
                    }
                    is SyncPlaybackEvent.Failed -> {
                        _isSyncConnected.value = false
                        _watchTogetherStatus.value = "disconnected"
                        // A dead session cannot say where it is any more.
                        sessionAnchor = null
                        driftCorrector.clear()
                        sessionAnswered.complete(Unit)
                    }
                    is SyncPlaybackEvent.CorrectiveSeek -> applyRemote {
                        // The host's clock has moved on from the last broadcast.
                        driftCorrector.follow(event.positionMs, playbackSync.serverNowMs(), true)
                        _syncSeekCommands.tryEmit(event.positionMs)
                    }

                    is SyncPlaybackEvent.SessionUpdate -> applyRemote {
                        val session = event.session
                        _watchTogetherStatus.value = session.status

                        // Point the session at what this player has open —
                        // either it has no video yet (sessions are created
                        // empty, so this is how the first video gets attached)
                        // or the host opened something else and it would
                        // otherwise go stale. Non-hosts get a 403 and this
                        // quietly no-ops for them.
                        if (session.videoPath != videoPath && !hasRepointedSessionVideo) {
                            hasRepointedSessionVideo = true
                            repointSessionVideo(sessionId)
                            return@applyRemote
                        }
                        recordSessionAnchor(session)

                        // A freshly-created session ("live") carries no playback
                        // intent yet — its position is 0 and nobody has pressed
                        // play. Adopting it would seek this player to 0 and
                        // pause it the moment it opens. Instead the first
                        // player to arrive publishes its own state.
                        if (!session.hasPlaybackIntent) {
                            // Defer seeding until ExoPlayer actually reports a
                            // state — at connect time it is still preparing, so
                            // publishing now would seed "paused at 0".
                            needsInitialPublish = true
                            return@applyRemote
                        }

                        needsInitialPublish = false
                        if (abs(session.positionMs - _currentPosition.value) > SYNC_DRIFT_TOLERANCE_MS) {
                            _syncSeekCommands.tryEmit(session.positionMs)
                        }
                        _playbackState.value =
                            if (session.isPlaying) PlaybackState.Playing else PlaybackState.Paused
                    }
                }
            }
        }

        // Clock sync. Greedy at first so the offset settles quickly, then
        // occasional — the correction loop is useless until we know what the
        // server's "now" is.
        viewModelScope.launch {
            repeat(CLOCK_SYNC_GREEDY_PINGS) {
                playbackSync.sendPing(sessionId)
                delay(CLOCK_SYNC_GREEDY_INTERVAL_MS)
            }
            while (true) {
                playbackSync.sendPing(sessionId)
                delay(CLOCK_SYNC_IDLE_INTERVAL_MS)
            }
        }
    }

    private fun recordSessionAnchor(session: SyncSessionState) {
        driftCorrector.isHost = session.hostDeviceId == deviceIdProvider.deviceId
        if (session.videoPath == videoPath && session.hasPlaybackIntent) {
            driftCorrector.follow(session.positionMs, session.anchorAtMs, session.isPlaying)
        } else {
            driftCorrector.clear()
        }
        sessionAnchor = if (session.videoPath == videoPath && session.hasPlaybackIntent) {
            SessionAnchor(session.positionMs, session.isPlaying, System.currentTimeMillis())
        } else {
            null
        }
        sessionAnswered.complete(Unit)
    }

    private inline fun applyRemote(block: () -> Unit) {
        isApplyingRemoteUpdate = true
        try {
            block()
        } finally {
            isApplyingRemoteUpdate = false
        }
    }

    /**
     * Records a playback failure (decode error / corrupt file / dropped
     * stream) surfaced by ExoPlayer's `onPlayerError`. Shown as a compact
     * in-player overlay by VideoPlayerScreen.
     */
    fun setPlayerError(message: String) {
        _playerError.value = message
        _playbackState.value = PlaybackState.Paused
    }

    /** Dismisses the error overlay without retrying (mirrors dismissClipError()). */
    fun dismissPlayerError() {
        _playerError.value = null
    }

    /**
     * Clears the error and asks VideoPlayerScreen to reload the stream
     * (re-`setMediaItem` + `prepare` on the same [streamUrl], resuming from
     * the last known position). The ViewModel doesn't hold the ExoPlayer
     * instance directly (it's owned by the Compose layer), so this bumps
     * [retryTrigger] to force that reload rather than calling ExoPlayer
     * methods here.
     */
    fun retryPlayback() {
        _playerError.value = null
        // With no source there is nothing to reload yet; resolve it again.
        if (_streamUrl.value.isBlank()) loadStreamUrl() else _retryTrigger.update { it + 1 }
    }

    fun skipToNext() {
        val queue = _playlistQueue.value
        val nextIndex = _currentQueueIndex.value + 1
        if (nextIndex < queue.size) {
            _currentQueueIndex.value = nextIndex
            _currentPosition.value = 0L
            play()
        }
    }

    fun skipToPrevious() {
        val prevIndex = _currentQueueIndex.value - 1
        if (prevIndex >= 0) {
            _currentQueueIndex.value = prevIndex
            _currentPosition.value = 0L
            play()
        }
    }

    fun skipIntro() {
        // Skip to a predefined intro end position
        seekTo(_currentPosition.value + 90_000L) // skip 90s
        _showSkipIntro.value = false
    }

    // ── Speed / Aspect ─────────────────────────────────────────────────────

    fun setPlaybackSpeed(speed: Float) {
        _playbackSpeed.value = speed
    }

    fun setVolume(percent: Int) {
        _volume.value = percent.coerceIn(0, MAX_VOLUME_PERCENT)
    }

    fun setAspectRatio(ratio: AspectRatio) {
        _aspectRatio.value = ratio
    }

    // ── Toggle settings ────────────────────────────────────────────────────

    fun toggleAutoPlayNext() {
        _autoPlayNext.update { !it }
    }

    fun toggleRememberPosition() {
        _rememberPosition.update { !it }
    }

    fun toggleHardwareDecoding() {
        _hardwareDecoding.update { !it }
    }

    // ── Lock / Controls ────────────────────────────────────────────────────

    fun toggleLock() {
        _isLocked.update { !it }
    }

    fun toggleControlsVisibility() {
        _controlsVisible.update { !it }
    }

    fun setControlsVisible(visible: Boolean) {
        _controlsVisible.value = visible
    }

    // ── Subtitles & Audio ──────────────────────────────────────────────────

    fun setSubtitle(index: Int) {
        _selectedSubtitleIndex.value = index
    }

    fun setSubtitleFontSize(size: Float) {
        _subtitleAppearance.update { it.copy(fontSize = size) }
    }

    fun setSubtitleBackgroundOpacity(opacity: Float) {
        _subtitleAppearance.update { it.copy(backgroundOpacity = opacity) }
    }

    fun setAudioTrack(index: Int) {
        _selectedAudioTrack.value = index
    }

    // ── Chapters ───────────────────────────────────────────────────────────

    fun seekToChapter(chapter: Chapter) {
        jumpTo(chapter.startTime)
        play()
    }

    // ── Playlist Queue ─────────────────────────────────────────────────────

    fun playFromQueue(index: Int) {
        if (index in _playlistQueue.value.indices) {
            _currentQueueIndex.value = index
            _currentPosition.value = 0L
            play()
        }
    }

    fun removeFromQueue(index: Int) {
        _playlistQueue.update { list ->
            list.toMutableList().also { it.removeAt(index) }
        }
    }

    fun moveInQueue(fromIndex: Int, toIndex: Int) {
        _playlistQueue.update { list ->
            list.toMutableList().also {
                val item = it.removeAt(fromIndex)
                it.add(toIndex, item)
            }
        }
    }

    fun toggleShuffle() {
        _shuffleEnabled.update { !it }
    }

    fun toggleRepeat() {
        _repeatEnabled.update { !it }
    }

    fun clearQueue() {
        _playlistQueue.value = _playlistQueue.value.filterIndexed { i, _ -> i == _currentQueueIndex.value }
        _currentQueueIndex.value = 0
    }

    // ── Bookmarks ──────────────────────────────────────────────────────────

    /** Bookmark the current playback position (label defaults to the timestamp). */
    fun addBookmark(label: String = "") {
        val timestamp = _currentPosition.value
        val resolvedLabel = label.ifBlank { "At ${formatTimestamp(timestamp)}" }
        viewModelScope.launchCatching({ report("Couldn't save the bookmark") }) {
            bookmarksRepository.addBookmark(videoPath, timestamp, resolvedLabel)
        }
    }

    fun removeBookmark(bookmarkId: String) {
        viewModelScope.launchCatching({ report("Couldn't delete the bookmark") }) {
            bookmarksRepository.deleteBookmark(bookmarkId)
        }
    }

    private fun report(message: String) {
        _userMessage.tryEmit(message)
    }

    /** Whether [bookmark] belongs to the video this player has open. */
    fun isCurrentVideo(bookmark: Bookmark): Boolean = bookmark.videoPath == videoPath

    private fun formatTimestamp(ms: Long): String {
        val totalSeconds = ms / 1000
        return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
    }

    fun toggleFavorite() {
        val nextState = !_isFavorite.value
        _isFavorite.value = nextState
        viewModelScope.launch {
            when (val result = videoRepository.setFavorite(videoPath, nextState)) {
                is Result.Success -> _isFavorite.value = result.data
                else -> _isFavorite.value = !nextState
            }
        }
    }

    /** Download the current video for offline playback. */
    fun startDownload() {
        val path = videoPath.takeIf { it.isNotBlank() } ?: return
        val name = _videoInfo.value?.name
            ?: path.substringAfterLast('/').ifBlank { "video" }
        viewModelScope.launch {
            val message = try {
                when (downloadsRepository.enqueue(path, name)) {
                    DownloadEnqueueResult.Started -> "Downloading \"$name\""
                    DownloadEnqueueResult.AlreadyDownloading -> "\"$name\" is already downloading"
                    DownloadEnqueueResult.AlreadyDownloaded -> "\"$name\" is already downloaded"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                "Couldn't start download: ${e.message ?: "unknown error"}"
            }
            _userMessage.emit(message)
        }
    }

    // ── Sleep timer ────────────────────────────────────────────────────────

    fun startSleepTimer(durationMs: Long) {
        sleepTimerJob?.cancel()
        _sleepTimerState.value = SleepTimerState(
            isActive = true,
            remainingMs = durationMs,
            totalMs = durationMs,
        )
        sleepTimerJob = viewModelScope.launch {
            var remaining = durationMs
            while (remaining > 0) {
                delay(1000L)
                remaining -= 1000L
                _sleepTimerState.value = _sleepTimerState.value.copy(remainingMs = remaining.coerceAtLeast(0))
            }
            pause()
            _sleepTimerState.value = SleepTimerState()
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _sleepTimerState.value = SleepTimerState()
    }

    // ── PiP ────────────────────────────────────────────────────────────────

    fun togglePiP() {
        _isPipMode.update { !it }
    }

    // ── Progress tracking ──────────────────────────────────────────────────

    /** Saves progress, but only once [mediaId] has actually become playable. */
    fun updateProgress(
        mediaId: String?,
        positionMs: Long,
        durationMs: Long,
        isCompleted: Boolean = false,
    ) {
        if (!loadedMedia.canSaveProgress(mediaId)) return
        _currentPosition.value = positionMs
        if (durationMs > 0L) {
            _duration.value = durationMs
        }
        val duration = _duration.value
        viewModelScope.launch {
            // The last save happens as the screen goes away; let it finish.
            withContext(NonCancellable) {
                videoRepository.updatePlaybackProgress(
                    videoPath = videoPath,
                    position = positionMs,
                    duration = duration,
                    isCompleted = isCompleted || isFinished(positionMs, duration),
                )
            }
        }
    }

    // ── In-player Clip Maker actions ───────────────────────────────────────

    fun enterClipMode() {
        val start = _currentPosition.value.coerceAtLeast(0L)
        _clipState.update {
            ClipMakerState(
                active = true,
                startMs = start,
                endMs = defaultClipEnd(start, _duration.value),
            )
        }
    }

    fun exitClipMode() {
        _clipState.value = ClipMakerState()
    }

    fun markClipStart() {
        _clipState.update { state ->
            val start = _currentPosition.value.coerceAtLeast(0L)
            val end = state.endMs ?: defaultClipEnd(start, _duration.value) ?: (start + MIN_CLIP_DURATION_MS)
            val (clampedStart, clampedEnd) = clampClipRange(start, end, _duration.value)
            state.copy(
                startMs = clampedStart,
                endMs = clampedEnd,
                savedClipId = null,
                errorMessage = null,
            )
        }
    }

    fun markClipEnd() {
        _clipState.update { state ->
            val start = state.startMs ?: _currentPosition.value.coerceAtLeast(0L)
            val proposedEnd = _currentPosition.value.coerceAtLeast(start + MIN_CLIP_DURATION_MS)
            val (clampedStart, clampedEnd) = clampClipRange(start, proposedEnd, _duration.value)
            state.copy(
                startMs = clampedStart,
                endMs = clampedEnd,
                savedClipId = null,
                errorMessage = null,
            )
        }
    }

    fun setClipRange(startMs: Long, endMs: Long) {
        _clipState.update { state ->
            val (start, end) = clampClipRange(startMs, endMs, _duration.value)
            state.copy(startMs = start, endMs = end, savedClipId = null, errorMessage = null)
        }
    }

    fun dismissClipError() {
        _clipState.update { it.copy(errorMessage = null) }
    }

    /**
     * Saves the current clip range. Uses the in-flight videoPath as the
     * server-side video reference (server resolves to video_id via
     * media_lookup, registering the video if necessary).
     */
    fun saveClip(title: String? = null) {
        val state = _clipState.value
        val start = state.startMs
        val end = state.endMs
        val problem = clipRangeProblem(start, end)
        if (start == null || end == null || problem != null) {
            val message = when (problem) {
                ClipRangeProblem.TooShort -> "Clip must be at least 1 second"
                ClipRangeProblem.TooLong -> "Clips can be up to 2 minutes"
                else -> "Set both start and end (end must be after start)"
            }
            _clipState.update { it.copy(errorMessage = message) }
            return
        }
        if (videoPath.isBlank()) {
            _clipState.update { it.copy(errorMessage = "Missing video reference") }
            return
        }
        _clipState.update { it.copy(isSaving = true, errorMessage = null) }
        viewModelScope.launch {
            val clipTitle = title?.takeIf { it.isNotBlank() }
                ?: SharedPath.name(videoPath).substringBeforeLast('.')
                    .ifBlank { "clip" }
            val result = clipsRepository.createClip(
                videoId = 0L,
                title = clipTitle,
                startSecs = start / 1000.0,
                endSecs = end / 1000.0,
                crop = null,
                videoPath = videoPath,
            )
            when (result) {
                is Result.Success -> _clipState.update {
                    it.copy(isSaving = false, savedClipId = result.data.id, errorMessage = null)
                }
                is Result.Error -> _clipState.update {
                    it.copy(isSaving = false, errorMessage = result.message ?: "Failed to save clip")
                }
                Result.Loading -> Unit
            }
        }
    }

    companion object {
        /** Max volume the player allows, as a percentage (VLC-style 200% boost ceiling). */
        const val MAX_VOLUME_PERCENT = 200

        private const val SYNC_DRIFT_TOLERANCE_MS = 500L
        private const val SESSION_ANSWER_TIMEOUT_MS = 3_000L

        private const val CLOCK_SYNC_GREEDY_PINGS = 5
        private const val CLOCK_SYNC_GREEDY_INTERVAL_MS = 1_000L
        private const val CLOCK_SYNC_IDLE_INTERVAL_MS = 15_000L


    }
}
