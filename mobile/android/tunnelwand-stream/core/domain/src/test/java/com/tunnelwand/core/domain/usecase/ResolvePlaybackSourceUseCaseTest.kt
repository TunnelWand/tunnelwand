package com.tunnelwand.core.domain.usecase

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ResolvePlaybackSourceUseCaseTest {

    private val downloads = FakeDownloadsRepository()
    private val videos = FakeVideoRepository()

    private fun resolver(token: String? = "t0ken") =
        ResolvePlaybackSourceUseCase(downloads, videos, FakeSessionTokens(token))

    @Test
    fun `a completed download is played locally without credentials`() = runTest {
        downloads.localPath = "file:///downloads/a.mp4"
        videos.streamUrl = null

        assertEquals(PlaybackSource("file:///downloads/a.mp4"), resolver()("a.mp4"))
    }

    @Test
    fun `otherwise the desktop stream is opened with the access token`() = runTest {
        assertEquals(
            PlaybackSource(videos.streamUrl!!, mapOf("Authorization" to "Bearer t0ken")),
            resolver()("a.mp4"),
        )
    }

    @Test
    fun `a blank token sends no header`() = runTest {
        assertEquals(emptyMap<String, String>(), resolver(token = " ")("a.mp4")?.headers)
    }

    @Test
    fun `there is no source without a download or a desktop`() = runTest {
        videos.streamUrl = null

        assertNull(resolver()("a.mp4"))
    }
}
