package com.tunnelwand.core.common

import kotlin.coroutines.cancellation.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class RunCatchingCancellableTest {

    @Test
    fun `values and failures are captured`() {
        assertEquals(1, runCatchingCancellable { 1 }.getOrNull())
        assertEquals("boom", runCatchingCancellable { error("boom") }.exceptionOrNull()?.message)
    }

    @Test
    fun `cancellation is rethrown`() {
        assertThrows(CancellationException::class.java) {
            runCatchingCancellable { throw CancellationException() }
        }
    }
}
