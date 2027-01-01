package com.tunnelwand.core.domain.rule

const val MIN_CLIP_DURATION_MS = 1_000L
const val DEFAULT_CLIP_DURATION_MS = 30_000L
const val MAX_CLIP_DURATION_MS = 120_000L

enum class ClipRangeProblem { Incomplete, TooShort, TooLong }

/** Why a clip from [startMs] to [endMs] cannot be saved, or null if it can. */
fun clipRangeProblem(startMs: Long?, endMs: Long?): ClipRangeProblem? = when {
    startMs == null || endMs == null || endMs <= startMs -> ClipRangeProblem.Incomplete
    endMs - startMs < MIN_CLIP_DURATION_MS -> ClipRangeProblem.TooShort
    endMs - startMs > MAX_CLIP_DURATION_MS -> ClipRangeProblem.TooLong
    else -> null
}

/** The suggested end for a clip starting at [startMs]; null if the video ends there. */
fun defaultClipEnd(startMs: Long, videoDurationMs: Long): Long? {
    val durationBound = videoDurationMs.takeIf { it > 0L }
    val maxEnd = minOf(startMs + DEFAULT_CLIP_DURATION_MS, startMs + MAX_CLIP_DURATION_MS)
        .let { end -> durationBound?.let { minOf(end, it) } ?: end }
    return maxEnd.takeIf { it > startMs }
}

/** Moves a proposed range inside the video and the clip length limits. */
fun clampClipRange(startMs: Long, endMs: Long, videoDurationMs: Long): Pair<Long, Long> {
    val durationBound = videoDurationMs.takeIf { it > 0L }
    val maxStart = durationBound
        ?.minus(MIN_CLIP_DURATION_MS)
        ?.coerceAtLeast(0L)
        ?: Long.MAX_VALUE
    val start = startMs.coerceAtLeast(0L).coerceAtMost(maxStart)
    val minEnd = start + MIN_CLIP_DURATION_MS
    val maxEndByClip = start + MAX_CLIP_DURATION_MS
    val maxEnd = durationBound?.let { minOf(maxEndByClip, it) } ?: maxEndByClip
    val end = endMs.coerceAtLeast(minEnd).coerceAtMost(maxEnd)
    return start to end
}
