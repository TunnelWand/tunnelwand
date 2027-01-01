package com.tunnelwand.core.domain.usecase

import com.tunnelwand.core.model.SavedProgress
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ResolveStartPositionUseCaseTest {

    private val videos = FakeVideoRepository()
    private val resolve = ResolveStartPositionUseCase(videos)

    private fun saved(positionMs: Long, lastWatchedMs: Long) =
        SavedProgress(positionMs, durationMs = 100_000L, isCompleted = false, lastWatchedMs = lastWatchedMs)

    @Test
    fun `the newer of the desktop and phone records wins`() = runTest {
        videos.server = saved(10_000L, lastWatchedMs = 1L)
        videos.local = saved(40_000L, lastWatchedMs = 2L)

        assertEquals(40_000L, resolve("a.mp4", requestedStartMs = 0L))
    }

    @Test
    fun `a desktop that does not answer in time is not waited for`() = runTest {
        videos.server = saved(10_000L, lastWatchedMs = 2L)
        videos.serverDelayMs = 60_000L
        videos.local = saved(40_000L, lastWatchedMs = 1L)

        assertEquals(40_000L, resolve("a.mp4", requestedStartMs = 0L))
        assertEquals(3_000L, currentTime)
    }

    @Test
    fun `with nothing saved the requested position is used`() = runTest {
        assertEquals(5_000L, resolve("a.mp4", requestedStartMs = 5_000L))
    }
}
