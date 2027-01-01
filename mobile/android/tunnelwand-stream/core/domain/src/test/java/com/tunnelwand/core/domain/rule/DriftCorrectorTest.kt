package com.tunnelwand.core.domain.rule

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DriftCorrectorTest {

    private val corrector = DriftCorrector().apply {
        follow(positionMs = 10_000, atServerMs = 1_000, isPlaying = true)
    }

    /** One tick at server time 2000, when the session is at 11 000. */
    private fun tickAt(positionMs: Long, nowMs: Long = 5_000, isPlaying: Boolean = true) =
        corrector.tick(positionMs, isPlaying, isBuffering = false, nowMs = nowMs, serverNowMs = 2_000)

    @Test
    fun `a player that is behind speeds up, within the limit`() {
        val correction = tickAt(positionMs = 9_000)

        assertEquals(1.04f, correction.rate)
        assertNull(correction.seekToMs)
        assertTrue(correction.report)
    }

    @Test
    fun `a player that is ahead slows down`() {
        assertTrue(tickAt(positionMs = 11_500).rate!! < 1.0f)
    }

    @Test
    fun `a player far behind jumps to just past the target`() {
        // Smoothed over ticks, so one late sample cannot force a jump.
        assertEquals(11_250L, tickAt(positionMs = -10_000).seekToMs)
    }

    @Test
    fun `small drift is left alone`() {
        assertNull(tickAt(positionMs = 11_020).rate)
    }

    @Test
    fun `pausing restores the normal rate`() {
        tickAt(positionMs = 9_000)

        assertEquals(1.0f, tickAt(positionMs = 9_000, nowMs = 6_000, isPlaying = false).rate)
    }

    @Test
    fun `nothing is corrected without an anchor or a server clock`() {
        corrector.clear()
        assertNull(tickAt(positionMs = 0).seekToMs)

        corrector.follow(10_000, 1_000, isPlaying = true)
        assertNull(corrector.tick(0, true, false, 5_000, serverNowMs = null).seekToMs)
    }

    @Test
    fun `a local seek is given time to reach the session`() {
        corrector.holdOff(nowMs = 5_000)

        assertNull(tickAt(positionMs = 60_000, nowMs = 6_000).seekToMs)
        assertTrue(tickAt(positionMs = 60_000, nowMs = 7_000).seekToMs != null)
    }

    @Test
    fun `the host is never corrected but keeps reporting`() {
        corrector.isHost = true

        val first = tickAt(positionMs = 0)
        assertNull(first.seekToMs)
        assertNull(first.rate)
        assertTrue(first.report)
        assertEquals(false, tickAt(positionMs = 0, nowMs = 5_500).report)
    }
}
