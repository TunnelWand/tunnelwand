package com.tunnelwand.feature.connection

import com.tunnelwand.core.domain.port.PairingQrDecoder
import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.ServerRepository
import com.tunnelwand.core.model.Server
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectionViewModelStateTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before fun setup() { Dispatchers.setMain(testDispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private fun vm() = ConnectionViewModel(serverRepository = FakeServerRepository(), noQrDecoder)

    @Test
    fun `updateServerUrl stores value`() = runTest {
        val v = vm()
        v.updateServerUrl("192.168.1.5:5697")
        assertEquals("192.168.1.5:5697", v.uiState.value.serverUrl)
    }

    @Test
    fun `updatePairingCode stores value`() = runTest {
        val v = vm()
        v.updatePairingCode("123456")
        assertEquals("123456", v.uiState.value.pairingCode)
    }

    @Test
    fun `updateEditingServerName stores value`() = runTest {
        val v = vm()
        v.updateEditingServerName("Living Room PC")
        assertEquals("Living Room PC", v.uiState.value.editingServerName)
    }

    @Test
    fun `setEditingServer pre-fills name into ui state`() = runTest {
        val v = vm()
        v.setEditingServer(
            Server(id = "s1", name = "Bedroom", host = "10.0.0.5", port = 5697, isPaired = true),
        )
        assertEquals("Bedroom", v.uiState.value.editingServerName)
    }
}

private class FakeServerRepository : ServerRepository {
    override fun getAllServers() = flowOf(emptyList<Server>())
    override fun observeActiveServer() = flowOf<Server?>(null)
    override suspend fun getServerById(id: String): Server? = null
    override suspend fun getActiveServer(): Server? = null
    override suspend fun hasPairedServer(): Boolean = false
    override suspend fun addServer(server: Server) {}
    override suspend fun updateServer(server: Server) {}
    override suspend fun deactivateServer(id: String) {}
    override suspend fun renameServer(id: String, name: String) {}
    override suspend fun deleteServer(id: String) {}
    override suspend fun setActiveServer(id: String) {}
    override suspend fun pairWithServer(
        host: String,
        port: Int,
        pairingCode: String,
        certSha256: String?,
    ) = Result.Error(IllegalStateException("not used"), "n/a")
    override suspend fun checkServerHealth(server: Server) = Result.Success(true)
}

/** No test here scans a QR code. */
private val noQrDecoder = PairingQrDecoder { null }
