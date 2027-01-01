package com.tunnelwand.core.domain.rule

import kotlin.math.abs

/** What the player should do after one tick of [DriftCorrector]. */
data class SyncCorrection(
    /** New playback rate, or null to leave it alone. */
    val rate: Float? = null,
    /** Position to jump to, or null. */
    val seekToMs: Long? = null,
    /** Whether to tell the desktop where this player is. */
    val report: Boolean = false,
)

/**
 * Keeps a Watch Together follower in step with the session.
 *
 * Drift is corrected by nudging the PLAYBACK RATE rather than seeking: a seek
 * rebuffers, and that rebuffer is itself drift, which is why seek-only designs
 * oscillate. A few percent is inaudible with pitch preserved. This mirrors
 * ExoPlayer's live speed control (proportional, clamped, with a deadband).
 *
 * The host is never corrected. Its reports are the clock everyone else follows.
 */
class DriftCorrector {

    var isHost: Boolean = false

    /** [positionMs] was true at server time [atServerMs]; null while not playing. */
    private var anchor: Pair<Long, Long>? = null

    /** Smoothed error; positive means this player is ahead. */
    private var errorMs = 0.0
    private var lastActionMs = 0L
    private var rate = 1.0f
    private var holdUntilMs = 0L

    /** The session's latest word on where playback is. */
    fun follow(positionMs: Long, atServerMs: Long, isPlaying: Boolean) {
        anchor = if (isPlaying && atServerMs > 0L) positionMs to atServerMs else null
    }

    /** The session can no longer say where it is. */
    fun clear() {
        anchor = null
    }

    /** Stop measuring while a local seek or play settles and reaches the session. */
    fun holdOff(nowMs: Long) {
        holdUntilMs = nowMs + SETTLE_MS
        errorMs = 0.0
    }

    /**
     * One step, fed with the player's real state. [serverNowMs] is null until
     * the server's clock has been estimated.
     */
    fun tick(
        positionMs: Long,
        isPlaying: Boolean,
        isBuffering: Boolean,
        nowMs: Long,
        serverNowMs: Long?,
    ): SyncCorrection {
        // A stalled player's position says nothing about sync.
        if (!isPlaying || isBuffering) return SyncCorrection(rate = changeRate(1.0f))
        if (isHost) return SyncCorrection(rate = changeRate(1.0f), report = dueNow(nowMs))

        val current = anchor
        if (current == null || serverNowMs == null) return SyncCorrection(rate = changeRate(1.0f))
        if (nowMs < holdUntilMs) return SyncCorrection()

        val target = current.first + (serverNowMs - current.second)
        errorMs = SMOOTHING * errorMs + (1 - SMOOTHING) * (positionMs - target)
        if (!dueNow(nowMs)) return SyncCorrection()

        val error = abs(errorMs)
        return when {
            error < DEADBAND_MS -> SyncCorrection(rate = changeRate(1.0f), report = true)

            // Too far gone for a rate change to close in reasonable time.
            error > HARD_SEEK_MS -> {
                holdOff(nowMs)
                SyncCorrection(
                    rate = changeRate(1.0f),
                    seekToMs = target + SEEK_OVERSHOOT_MS,
                    report = true,
                )
            }

            else -> {
                val nudged = (1.0 - GAIN * errorMs / 1000.0).coerceIn(MIN_RATE, MAX_RATE)
                SyncCorrection(rate = changeRate(nudged.toFloat()), report = true)
            }
        }
    }

    /** At most one action a second, the limit ExoPlayer uses. */
    private fun dueNow(nowMs: Long): Boolean {
        if (nowMs - lastActionMs < ACTION_INTERVAL_MS) return false
        lastActionMs = nowMs
        return true
    }

    private fun changeRate(next: Float): Float? {
        if (abs(next - rate) <= 0.001f) return null
        rate = next
        return next
    }

    private companion object {
        /** Below this two screens look identical, and chasing it makes the rate twitch. */
        const val DEADBAND_MS = 50.0
        const val GAIN = 0.15
        const val MIN_RATE = 0.96
        const val MAX_RATE = 1.04
        const val SMOOTHING = 0.7
        const val ACTION_INTERVAL_MS = 1_000L
        const val HARD_SEEK_MS = 4_000.0
        const val SEEK_OVERSHOOT_MS = 250L
        const val SETTLE_MS = 2_000L
    }
}
