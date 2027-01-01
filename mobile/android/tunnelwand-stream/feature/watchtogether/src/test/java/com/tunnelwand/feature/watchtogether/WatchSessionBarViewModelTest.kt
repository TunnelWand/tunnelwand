package com.tunnelwand.feature.watchtogether

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.PlaybackSync
import com.tunnelwand.core.domain.port.WatchRoomRepository
import java.io.IOException
import java.lang.reflect.Proxy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WatchSessionBarViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @Before fun setup() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private inline fun <reified T> unused(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
            error(method.name)
        } as T

    private val active = MutableStateFlow<String?>(null)

    private val sync = object : PlaybackSync by unused<PlaybackSync>() {
        override val activeSession = active
    }

    private val rooms = object : WatchRoomRepository by unused<WatchRoomRepository>() {
        override suspend fun getRoom(id: String) = Result.Error(IOException("offline"))
    }

    @Test
    fun `leaving the room clears the bar while it is polling`() = runTest(dispatcher) {
        val vm = WatchSessionBarViewModel(rooms, sync)
        active.value = "room-1"
        assertEquals("room-1", vm.state.value.sessionId)

        active.value = null

        assertNull(vm.state.value.sessionId)
    }
}
