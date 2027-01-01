package com.tunnelwand.core.common

import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class LaunchCatchingTest {

    private val errors = mutableListOf<String?>()

    @Test
    fun `a failure reaches the handler`() = runBlocking {
        launchCatching({ errors += it.message }) { error("disk full") }.join()

        assertEquals(listOf<String?>("disk full"), errors)
    }

    @Test
    fun `cancellation is not reported`() = runBlocking {
        launchCatching({ errors += it.message }) { delay(10_000) }.cancelAndJoin()

        assertEquals(emptyList<String?>(), errors)
    }
}
