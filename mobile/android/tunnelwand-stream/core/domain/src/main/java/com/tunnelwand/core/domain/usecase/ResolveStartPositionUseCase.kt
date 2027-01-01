package com.tunnelwand.core.domain.usecase

import com.tunnelwand.core.common.runCatchingCancellable
import com.tunnelwand.core.domain.port.VideoRepository
import com.tunnelwand.core.domain.rule.resolveStartPosition
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/** Where to resume a video, from what the desktop and this phone remember. */
class ResolveStartPositionUseCase @Inject constructor(
    private val videoRepository: VideoRepository,
) {

    suspend operator fun invoke(videoPath: String, requestedStartMs: Long): Long {
        // A short leash: an unreachable desktop must not hold up playback of a
        // downloaded file for the client's full connect timeout.
        val server = withTimeoutOrNull(SERVER_PROGRESS_TIMEOUT_MS) {
            videoRepository.getServerProgress(videoPath)
        }
        val local = runCatchingCancellable { videoRepository.getLocalProgress(videoPath) }.getOrNull()
        return resolveStartPosition(null, server, local, requestedStartMs)
    }

    private companion object {
        const val SERVER_PROGRESS_TIMEOUT_MS = 3_000L
    }
}
