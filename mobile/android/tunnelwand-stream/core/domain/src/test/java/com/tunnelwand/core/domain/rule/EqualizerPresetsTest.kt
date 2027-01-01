package com.tunnelwand.core.domain.rule

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EqualizerPresetsTest {

    @Test
    fun `every preset defines all five bands within the UI range`() {
        assertEquals(8, EqualizerPresets.GAINS.size)
        EqualizerPresets.GAINS.forEach { (preset, gains) ->
            assertEquals("preset $preset bands", EqualizerPresets.BANDS.toSet(), gains.keys)
            gains.forEach { (band, gain) ->
                assertTrue("$preset/$band gain $gain out of range", gain in -12f..12f)
            }
        }
    }

    @Test
    fun `Flat preset is all zeroes`() {
        assertTrue(EqualizerPresets.GAINS.getValue("Flat").values.all { it == 0f })
    }

    @Test
    fun `Bass Boost lifts the low bands`() {
        val gains = EqualizerPresets.GAINS.getValue("Bass Boost")
        assertTrue(gains.getValue("60Hz") > 0f)
        assertTrue(gains.getValue("14kHz") == 0f)
    }
}
