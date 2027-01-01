package com.tunnelwand.core.domain.rule

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClipRangeTest {

    @Test
    fun `a clip needs both ends and a length inside the limits`() {
        assertEquals(ClipRangeProblem.Incomplete, clipRangeProblem(null, 5_000L))
        assertEquals(ClipRangeProblem.Incomplete, clipRangeProblem(5_000L, 5_000L))
        assertEquals(ClipRangeProblem.TooShort, clipRangeProblem(0L, 999L))
        assertEquals(ClipRangeProblem.TooLong, clipRangeProblem(0L, 120_001L))
        assertNull(clipRangeProblem(0L, 1_000L))
        assertNull(clipRangeProblem(0L, 120_000L))
    }

    @Test
    fun `the suggested end is thirty seconds on, capped at the end of the video`() {
        assertEquals(40_000L, defaultClipEnd(10_000L, videoDurationMs = 100_000L))
        assertEquals(20_000L, defaultClipEnd(10_000L, videoDurationMs = 20_000L))
        assertEquals(40_000L, defaultClipEnd(10_000L, videoDurationMs = 0L))
        assertNull(defaultClipEnd(20_000L, videoDurationMs = 20_000L))
    }

    @Test
    fun `a proposed range is moved inside the video and the length limits`() {
        assertEquals(0L to 120_000L, clampClipRange(-5L, 500_000L, videoDurationMs = 600_000L))
        assertEquals(59_000L to 60_000L, clampClipRange(90_000L, 95_000L, videoDurationMs = 60_000L))
        assertEquals(10_000L to 11_000L, clampClipRange(10_000L, 10_000L, videoDurationMs = 0L))
    }
}
