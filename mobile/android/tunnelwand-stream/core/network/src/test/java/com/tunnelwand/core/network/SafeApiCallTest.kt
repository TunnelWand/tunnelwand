package com.tunnelwand.core.network

import com.tunnelwand.core.common.Result
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SafeApiCallTest {

    private fun <T> call(block: suspend () -> T): Result<T> =
        runBlocking { safeApiCall(Dispatchers.Unconfined, block) }

    @Test
    fun `a network failure is an error with a readable message`() {
        val result = call<Unit> { throw IOException("reset") }

        assertEquals("Network error: reset", (result as Result.Error).message)
    }

    @Test
    fun `an unreadable response is an error, not a crash`() {
        val result = call<Unit> { throw IllegalStateException("bad json") }

        assertEquals("bad json", (result as Result.Error).message)
    }

    @Test
    fun `cancellation is not turned into an error`() {
        assertThrows(CancellationException::class.java) {
            call<Unit> { throw CancellationException() }
        }
    }
}
