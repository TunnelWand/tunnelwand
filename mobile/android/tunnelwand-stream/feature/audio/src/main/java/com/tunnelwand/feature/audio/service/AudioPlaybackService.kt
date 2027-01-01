package com.tunnelwand.feature.audio.service

import com.tunnelwand.core.domain.usecase.ObserveEqualizerUseCase
import com.tunnelwand.core.ui.audio.EqualizerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import android.content.Context
import android.media.AudioManager
import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.tunnelwand.core.domain.port.SessionTokens
import com.tunnelwand.core.domain.port.authorizationHeaders
import dagger.hilt.android.AndroidEntryPoint
import okhttp3.OkHttpClient
import javax.inject.Inject

/**
 * Foreground [MediaSessionService] that owns the audio ExoPlayer so playback
 * survives leaving the screen / backgrounding the app. Media3 automatically
 * publishes the "Now Playing" notification with transport controls and routes
 * media-button / headset / lockscreen commands back to the player.
 *
 * The UI ([com.tunnelwand.feature.audio.AudioPlayerScreen]) connects to this
 * service with a MediaController rather than holding its own player.
 */
@UnstableApi
@AndroidEntryPoint
class AudioPlaybackService : MediaSessionService() {

    @Inject
    lateinit var sessionTokens: SessionTokens

    @Inject
    lateinit var okHttpClient: OkHttpClient

    @Inject
    lateinit var observeEqualizer: ObserveEqualizerUseCase

    private var mediaSession: MediaSession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var equalizer: EqualizerController? = null

    override fun onCreate() {
        super.onCreate()

        // Auth header for streamed (http/https) sources; file:// downloads ignore it.
        val headers = sessionTokens.authorizationHeaders()
        // OkHttp, not DefaultHttpDataSource: the desktop serves HTTPS with a
        // self-signed certificate, and the platform HTTP stack has no way to
        // validate it. The injected client carries the pinned trust manager,
        // so playback is checked against the same certificate as every other
        // request.
        val httpFactory = OkHttpDataSource.Factory(okHttpClient)
            .setDefaultRequestProperties(headers)
        val dataSourceFactory = DefaultDataSource.Factory(this, httpFactory)

        // Chosen here so the equalizer can attach to the player's audio output.
        val sessionId = (getSystemService(Context.AUDIO_SERVICE) as AudioManager)
            .generateAudioSessionId()

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
            .also { it.setAudioSessionId(sessionId) }

        // Here rather than on a screen, so changes apply while any screen is up
        // and during background playback.
        val effects = EqualizerController(sessionId).also { equalizer = it }
        scope.launch { observeEqualizer().collect(effects::apply) }

        mediaSession = MediaSession.Builder(this, player)
            .setId(SESSION_ID)
            .apply { sessionActivity()?.let { setSessionActivity(it) } }
            .build()
    }

    /**
     * Intent fired when the user taps the media notification. Without this the
     * notification's `contentIntent` is null and tapping it does nothing —
     * every other media app reopens the player, so tapping ours felt broken.
     *
     * SINGLE_TOP so an already-running app is resumed via `onNewIntent`.
     * MainActivity has no `launchMode`, so a plain launcher intent would stack
     * a second Activity instance and drop in-app navigation state.
     */
    private fun sessionActivity(): PendingIntent? {
        val launchIntent = packageManager
            .getLaunchIntentForPackage(packageName)
            ?.apply { addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP) }
            ?: return null

        return PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    /** Stop the service if the user swipes the app away while paged/idle. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        equalizer?.release()
        equalizer = null
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }

    companion object {
        /** Must be unique per process: Media3 rejects duplicate session ids. */
        const val SESSION_ID = "tunnelwand.audio.session"
    }
}
