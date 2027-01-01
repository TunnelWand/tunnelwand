package com.tunnelwand.feature.player.service

import com.tunnelwand.core.domain.usecase.ObserveEqualizerUseCase
import com.tunnelwand.core.ui.audio.EqualizerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager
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
 * Foreground [MediaSessionService] that owns the video ExoPlayer, mirroring
 * [com.tunnelwand.feature.audio.service.AudioPlaybackService].
 *
 * Video previously built its player inline in the composable, which meant no
 * system "Now Playing" notification, no lock-screen or headset controls, and
 * playback dying with the screen. Hosting it here gets all of that from media3
 * for free.
 *
 * The UI drives this player through a MediaController rather than holding its
 * own — see `VideoPlayerScreen`.
 */
@UnstableApi
@AndroidEntryPoint
class VideoPlaybackService : MediaSessionService() {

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

        val headers = sessionTokens.authorizationHeaders()
        // DefaultDataSource resolves file:///content:// (offline downloads)
        // locally and delegates http(s) (streaming) to the auth-header factory.
        // OkHttp, not DefaultHttpDataSource: the desktop serves HTTPS with a
        // self-signed certificate, and the platform HTTP stack has no way to
        // validate it. The injected client carries the pinned trust manager,
        // so playback is checked against the same certificate as every other
        // request.
        val httpFactory = OkHttpDataSource.Factory(okHttpClient)
            .setDefaultRequestProperties(headers)
        val dataSourceFactory = DefaultDataSource.Factory(this, httpFactory)

        // Generated here (not read back from the player) so the equalizer and
        // volume-boost effects can attach to the same session — a
        // MediaController cannot expose an audio session id to the UI.
        val sessionId = (getSystemService(Context.AUDIO_SERVICE) as AudioManager)
            .generateAudioSessionId()
        audioSessionId = sessionId

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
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

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    /** Tapping the notification reopens the app rather than doing nothing. */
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

    /** Stop the service if the user swipes the app away while idle. */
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
        audioSessionId = null
        super.onDestroy()
    }

    companion object {
        /** Must be unique per process: Media3 rejects duplicate session ids. */
        const val SESSION_ID = "tunnelwand.video.session"

        /**
         * Audio session id of the live player, published for the UI's
         * equalizer / volume-boost effects. Null until the service is created.
         */
        @Volatile
        var audioSessionId: Int? = null
            private set
    }
}
