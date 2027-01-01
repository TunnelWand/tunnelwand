package com.tunnelwand.core.ui.pip

import android.app.Activity
import android.app.PictureInPictureParams
import android.os.Build
import android.util.Rational
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object VideoPipController {
    @Volatile
    private var enabled = false

    @Volatile
    private var aspectRatio = Rational(16, 9)

    var isInPictureInPictureMode by mutableStateOf(false)
        private set

    /**
     * Invoked when the PiP window is dismissed via its close (X) button so the
     * player screen can stop playback and leave. Registered by the player.
     */
    var onPipClosed: (() -> Unit)? = null

    fun setEnabled(activity: Activity?, enabled: Boolean) {
        this.enabled = enabled
        // Always push fresh params so auto-enter is turned OFF again when the
        // video isn't playing — otherwise Android 12+ keeps auto-entering PiP on
        // home-press even after we disable it.
        if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            activity.setPictureInPictureParams(buildParams(autoEnter = enabled))
        }
    }

    /**
     * Match the PiP window's aspect ratio to the video so it fills the window
     * instead of letterboxing inside the default 16:9 frame. Android requires
     * the ratio to stay within 0.418410..2.390000 — clamp to that range.
     */
    fun setVideoSize(activity: Activity?, width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        val clamped = (width.toFloat() / height.toFloat()).coerceIn(0.418410f, 2.39f)
        val rational = Rational(clamped.times(1000).toInt(), 1000)
        if (rational == aspectRatio) return
        aspectRatio = rational
        if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            activity.setPictureInPictureParams(buildParams(autoEnter = enabled))
        }
    }

    fun clear(activity: Activity? = null) {
        enabled = false
        aspectRatio = Rational(16, 9)
        // Push autoEnter=false to the activity too — only resetting the local
        // flag leaves the last setAutoEnterEnabled(true) in effect, so a later
        // home-press from ANY screen would auto-enter PiP with the whole app.
        if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            activity.setPictureInPictureParams(buildParams(autoEnter = false))
        }
    }

    /** Called by the host activity when the PiP window's close button is tapped. */
    fun notifyPipClosed() {
        onPipClosed?.invoke()
    }

    @Volatile
    private var lastPipExitAtMs = 0L

    fun updatePictureInPictureMode(value: Boolean) {
        if (!value && isInPictureInPictureMode) {
            lastPipExitAtMs = android.os.SystemClock.uptimeMillis()
        }
        isInPictureInPictureMode = value
    }

    /**
     * True only within a short window after leaving PiP — lets the activity's
     * onStop distinguish "PiP closed via X" (exit → onStop, no resume) from
     * "PiP expanded back to full screen" (exit, stays resumed). Consumes the
     * marker so a stale exit can't trigger a spurious close later.
     */
    fun consumeRecentPipExit(): Boolean {
        val recent = android.os.SystemClock.uptimeMillis() - lastPipExitAtMs < 1_000L
        lastPipExitAtMs = 0L
        return recent
    }

    fun enter(activity: Activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (activity.isChangingConfigurations || activity.isInPictureInPictureMode) return

        activity.enterPictureInPictureMode(buildParams(autoEnter = false))
    }

    fun enterIfEnabled(activity: Activity) {
        if (!enabled) return
        enter(activity)
    }

    private fun buildParams(autoEnter: Boolean): PictureInPictureParams {
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(aspectRatio)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnter)
        }

        return builder.build()
    }
}
