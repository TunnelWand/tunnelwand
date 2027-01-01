package com.tunnelwand.core.domain.rule

import com.tunnelwand.core.model.SavedProgress

/** Past this share of its duration a video counts as finished. */
const val COMPLETED_FRACTION = 0.95

/** Where a Watch Together session was when this device last heard from it. */
data class SessionAnchor(
    val positionMs: Long,
    val isPlaying: Boolean,
    val receivedAtMs: Long,
) {
    /** A playing session has moved on since the update arrived. */
    fun positionAt(nowMs: Long): Long =
        if (isPlaying) positionMs + (nowMs - receivedAtMs).coerceAtLeast(0L) else positionMs
}

/**
 * [sessionPositionMs] if the session has one, else [fallback]. The session is
 * asked again afterwards, because it can answer while [fallback] is suspended.
 */
suspend fun sessionPositionOr(
    sessionPositionMs: () -> Long?,
    fallback: suspend () -> Long,
): Long {
    sessionPositionMs()?.let { return it }
    val position = fallback()
    return sessionPositionMs() ?: position
}

/**
 * Where a freshly opened video should start.
 *
 * A Watch Together session wins over anything saved. Otherwise the newer of the
 * desktop's and this phone's records is used, then [requestedStartMs] from
 * navigation. A finished video starts over.
 */
fun resolveStartPosition(
    sessionPositionMs: Long?,
    server: SavedProgress?,
    local: SavedProgress?,
    requestedStartMs: Long,
): Long {
    if (sessionPositionMs != null) return sessionPositionMs.coerceAtLeast(0L)
    // A save the desktop never received (offline, dropped request) leaves this
    // phone ahead of it. A tie goes to the desktop.
    val saved = listOfNotNull(server, local).maxByOrNull { it.lastWatchedMs }
        ?: return requestedStartMs.coerceAtLeast(0L)
    val finished = saved.isCompleted || isFinished(saved.positionMs, saved.durationMs)
    return if (finished) 0L else saved.positionMs.coerceAtLeast(0L)
}

fun isFinished(positionMs: Long, durationMs: Long): Boolean =
    durationMs > 0L && positionMs >= (durationMs * COMPLETED_FRACTION).toLong()
