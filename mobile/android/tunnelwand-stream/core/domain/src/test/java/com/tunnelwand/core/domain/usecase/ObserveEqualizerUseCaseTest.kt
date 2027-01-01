package com.tunnelwand.core.domain.usecase

import com.tunnelwand.core.domain.rule.EqualizerPresets
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class ObserveEqualizerUseCaseTest {

    private val settings = FakeSettingsRepository()
    private val observe = ObserveEqualizerUseCase(settings)

    @Test
    fun `a named preset supplies its own bands`() = runTest {
        settings.equalizerPreset.value = "Bass Boost"
        settings.equalizerBands.value = mapOf("60Hz" to -3f)

        assertEquals(EqualizerPresets.GAINS["Bass Boost"], observe().first().bands)
    }

    @Test
    fun `a custom setup restores the saved bands and effects`() = runTest {
        settings.equalizerPreset.value = EqualizerPresets.CUSTOM
        settings.equalizerBands.value = mapOf("60Hz" to -3f)
        settings.equalizerBassBoost.value = 400f
        settings.equalizerVirtualizer.value = 200f

        val equalizer = observe().first()

        assertEquals(mapOf("60Hz" to -3f), equalizer.bands)
        assertEquals(400f, equalizer.bassBoost)
        assertEquals(200f, equalizer.virtualizer)
    }
}
