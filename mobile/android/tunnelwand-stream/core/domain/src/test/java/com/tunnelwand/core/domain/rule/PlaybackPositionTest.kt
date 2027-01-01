package com.tunnelwand.core.domain.rule

import com.tunnelwand.core.model.SavedProgress
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackPositionTest {

    private fun saved(
        positionMs: Long,
        durationMs: Long = 100_000L,
        isCompleted: Boolean = false,
        lastWatchedMs: Long = 1_000L,
    ) = SavedProgress(positionMs, durationMs, isCompleted, lastWatchedMs)

    private fun start(
        session: Long? = null,
        server: SavedProgress? = null,
        local: SavedProgress? = null,
        requested: Long = 0L,
    ) = resolveStartPosition(session, server, local, requested)

    @Test
    fun `equally recent records favour the desktop over the phone and the navigation argument`() {
        assertEquals(40_000L, start(server = saved(40_000L), local = saved(20_000L), requested = 5_000L))
    }

    @Test
    fun `the newer record wins, so progress the desktop never received survives`() {
        val older = saved(10_000L, lastWatchedMs = 1_000L)
        val newer = saved(40_000L, lastWatchedMs = 2_000L)

        assertEquals(40_000L, start(server = older, local = newer))
        assertEquals(40_000L, start(server = newer, local = older))
    }

    @Test
    fun `the phone record is used when the desktop has nothing to offer`() {
        assertEquals(20_000L, start(local = saved(20_000L)))
    }

    @Test
    fun `the navigation argument is used when nothing is saved`() {
        assertEquals(5_000L, start(requested = 5_000L))
        assertEquals(0L, start())
    }

    @Test
    fun `a finished video starts over`() {
        assertEquals(0L, start(server = saved(95_000L), requested = 95_000L))
        assertEquals(0L, start(local = saved(10_000L, isCompleted = true)))
        assertEquals(94_999L, start(server = saved(94_999L)))
    }

    @Test
    fun `only the newer record decides whether the video is finished`() {
        val unfinished = saved(30_000L, lastWatchedMs = 2_000L)
        val finished = saved(99_000L, lastWatchedMs = 1_000L)

        assertEquals(30_000L, start(server = unfinished, local = finished))
        assertEquals(0L, start(server = finished, local = finished.copy(lastWatchedMs = 3_000L)))
    }

    @Test
    fun `a session position that arrives during the saved lookup wins`() = runBlocking {
        var session: Long? = null

        val position = sessionPositionOr({ session }) {
            session = 1_800_000L
            300_000L
        }

        assertEquals(1_800_000L, position)
    }

    @Test
    fun `saved progress is only looked up when the session has no position`() = runBlocking {
        assertEquals(0L, sessionPositionOr({ 0L }) { error("not needed") })
        assertEquals(300_000L, sessionPositionOr({ null }) { 300_000L })
    }

    @Test
    fun `an unknown duration does not count as finished`() {
        assertEquals(30_000L, start(local = saved(30_000L, durationMs = 0L)))
    }

    @Test
    fun `a watch together session overrides saved progress, including at zero`() {
        assertEquals(70_000L, start(session = 70_000L, server = saved(40_000L)))
        assertEquals(0L, start(session = 0L, server = saved(40_000L), requested = 5_000L))
    }

    @Test
    fun `a playing session has moved on since its update and a paused one has not`() {
        assertEquals(12_000L, SessionAnchor(10_000L, true, 500L).positionAt(2_500L))
        assertEquals(10_000L, SessionAnchor(10_000L, false, 500L).positionAt(2_500L))
    }
}
