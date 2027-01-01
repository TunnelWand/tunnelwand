package com.tunnelwand.core.domain.usecase

import com.tunnelwand.core.common.runCatchingCancellable
import com.tunnelwand.core.domain.port.DownloadsRepository
import com.tunnelwand.core.domain.port.SessionTokens
import com.tunnelwand.core.domain.port.VideoRepository
import com.tunnelwand.core.domain.port.authorizationHeaders
import javax.inject.Inject

/** What a player should open: a URI and the headers needed to fetch it. */
data class PlaybackSource(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
)

/** Offline first: a completed download, otherwise the desktop's stream. */
class ResolvePlaybackSourceUseCase @Inject constructor(
    private val downloadsRepository: DownloadsRepository,
    private val videoRepository: VideoRepository,
    private val sessionTokens: SessionTokens,
) {

    /** Null when there is no download and no stream URL could be built. */
    suspend operator fun invoke(videoPath: String): PlaybackSource? {
        // Plays without the server or a network.
        val localUri = runCatchingCancellable { downloadsRepository.completedLocalPath(videoPath) }.getOrNull()
        if (localUri != null) return PlaybackSource(localUri)

        val url = runCatchingCancellable { videoRepository.getStreamUrl(videoPath) }.getOrNull() ?: return null
        return PlaybackSource(url, sessionTokens.authorizationHeaders())
    }
}
