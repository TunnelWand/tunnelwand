package com.tunnelwand.feature.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoadedMediaTest {

    @Test
    fun `nothing is saved before the video is ready`() {
        val media = LoadedMedia()
        assertFalse(media.canSaveProgress("a"))

        media.load("a")
        assertFalse(media.canSaveProgress("a"))

        media.markReady("a")
        assertTrue(media.canSaveProgress("a"))
    }

    @Test
    fun `the previous video left in the shared player is never ours`() {
        val media = LoadedMedia()
        media.load("new")
        media.markReady("old")

        assertFalse(media.owns("old"))
        assertFalse(media.owns(null))
        assertFalse(media.canSaveProgress("old"))
        assertFalse(media.canSaveProgress("new"))
        assertFalse(media.hasPlayed)
    }

    @Test
    fun `a reload waits for ready again but remembers it has played`() {
        val media = LoadedMedia()
        media.load("a")
        media.markReady("a")
        media.load("a")

        assertFalse(media.canSaveProgress("a"))
        assertTrue(media.hasPlayed)
    }
}
