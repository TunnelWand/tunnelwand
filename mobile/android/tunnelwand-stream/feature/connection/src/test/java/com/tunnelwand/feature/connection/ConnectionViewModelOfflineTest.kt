package com.tunnelwand.feature.connection

import com.tunnelwand.core.domain.port.PairingQrDecoder
import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.ServerRepository
import com.tunnelwand.core.model.ConnectionState
import com.tunnelwand.core.model.Server
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * A desktop that doesn't answer a health check is offline, not gone: it must
 * stay paired and active (seen on the emulator: one failed check at launch
 * sent the next launch to the Connect Hub instead of Home).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ConnectionViewModelOfflineTest {

    @Before fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private val server = Server(
        id = "pc", name = "Desk", host = "192.168.1.5", port = 3030,
        isPaired = true, isActive = true, certSha256 = "ab".repeat(32),
    )

    private class Repo(active: Server?, var health: Result<Boolean>) : ServerRepository {
        val active = MutableStateFlow(active)
        val deactivated = mutableListOf<String>()
        val deleted = mutableListOf<String>()
        var healthChecks = 0
        var writeFailure: Exception? = null
        var healthGate: CompletableDeferred<Unit>? = null
        override fun getAllServers() = flowOf(listOfNotNull(active.value))
        override fun observeActiveServer() = active
        override suspend fun getServerById(id: String): Server? = active.value?.takeIf { it.id == id }
        override suspend fun getActiveServer(): Server? = active.value
        override suspend fun hasPairedServer(): Boolean = active.value != null
        override suspend fun addServer(server: Server) {}
        override suspend fun updateServer(server: Server) {}
        override suspend fun deactivateServer(id: String) { deactivated += id }
        override suspend fun renameServer(id: String, name: String) { writeFailure?.let { throw it } }
        override suspend fun deleteServer(id: String) {
            writeFailure?.let { throw it }
            deleted += id
        }
        override suspend fun setActiveServer(id: String) {}
        var pairResult: Result<Server> = Result.Error(IllegalStateException("unused"), "unused")
        var pairGate: CompletableDeferred<Unit>? = null
        var pairCalls = 0
        override suspend fun pairWithServer(
            host: String, port: Int, pairingCode: String, certSha256: String?,
        ): Result<Server> {
            pairCalls++
            pairGate?.await()
            return pairResult
        }
        override suspend fun checkServerHealth(server: Server): Result<Boolean> {
            healthChecks++
            healthGate?.await()
            return health
        }
    }

    private fun offline() = Result.Error(java.net.ConnectException("refused"), "Can't reach 192.168.1.5:3030.")

    @Test
    fun `an unreachable active server stays paired and shows as offline`() = runTest {
        val repo = Repo(server, offline())
        val vm = ConnectionViewModel(repo, noQrDecoder)

        assertEquals(1, repo.healthChecks)
        assertTrue(repo.deactivated.isEmpty())
        assertTrue(repo.deleted.isEmpty())
        val state = vm.uiState.value
        assertTrue(state.activeServerOffline)
        // Offline is shown on the hub, not as an error screen.
        assertFalse(state.connectionState is ConnectionState.Error)
    }

    @Test
    fun `a database failure while editing saved servers does not crash`() = runTest {
        val repo = Repo(server, Result.Success(true))
        val vm = ConnectionViewModel(repo, noQrDecoder)
        repo.writeFailure = IllegalStateException("database is full")

        vm.deleteServer(server.id)
        vm.editServerName(server.id, "Study")

        assertTrue(repo.deleted.isEmpty())
    }

    @Test
    fun `adding a server leaves the connected one alone and allows pairing`() = runTest {
        val repo = Repo(server, Result.Success(true))
        val vm = ConnectionViewModel(repo, noQrDecoder)
        assertTrue(vm.uiState.value.isBusy)

        vm.startAddingServer()
        vm.retryActiveServer()

        assertEquals(ConnectionState.Disconnected, vm.uiState.value.connectionState)
        assertFalse(vm.uiState.value.isBusy)
        assertTrue(repo.deactivated.isEmpty())

        repo.pairResult = Result.Success(server.copy(id = "laptop"))
        vm.connectToServer("192.168.1.6", 3030, "ABCD-EFGH", "ab".repeat(32))

        assertEquals(1, repo.pairCalls)
        assertTrue(vm.uiState.value.connectionState is ConnectionState.Connected)
    }

    @Test
    fun `a false health answer is treated the same way`() = runTest {
        val repo = Repo(server, Result.Success(false))
        val vm = ConnectionViewModel(repo, noQrDecoder)
        assertTrue(repo.deactivated.isEmpty())
        assertTrue(vm.uiState.value.activeServerOffline)
    }

    @Test
    fun `retry on the offline card connects once the desktop is back`() = runTest {
        val repo = Repo(server, offline())
        val vm = ConnectionViewModel(repo, noQrDecoder)

        repo.health = Result.Success(true)
        vm.retryActiveServer()

        assertEquals(2, repo.healthChecks)
        assertFalse(vm.uiState.value.activeServerOffline)
        assertTrue(vm.uiState.value.connectionState is ConnectionState.Connected)
        assertTrue(repo.deactivated.isEmpty())
    }

    @Test
    fun `choosing an unreachable saved server shows the error without deactivating it`() = runTest {
        val repo = Repo(server, offline())
        val vm = ConnectionViewModel(repo, noQrDecoder)

        vm.setDefaultServer(server.id)

        assertTrue(repo.deactivated.isEmpty())
        val state = vm.uiState.value.connectionState
        assertTrue(state is ConnectionState.Error)
        assertEquals("Can't reach 192.168.1.5:3030.", vm.uiState.value.errorMessage)
    }

    // The error screen pops right after calling retry; the hub must already
    // see Connecting, or it navigates straight back to the stale error.
    @Test
    fun `try again moves to Connecting before the check finishes`() = runTest {
        val repo = Repo(server, offline())
        val vm = ConnectionViewModel(repo, noQrDecoder)
        vm.setDefaultServer(server.id)

        repo.health = Result.Success(true)
        repo.healthGate = CompletableDeferred()
        vm.retryConnection()

        assertEquals(ConnectionState.Connecting, vm.uiState.value.connectionState)
        repo.healthGate!!.complete(Unit)
        assertTrue(vm.uiState.value.connectionState is ConnectionState.Connected)
        assertTrue(repo.deactivated.isEmpty())
    }

    private fun ConnectionViewModel.fillManualForm() {
        updateServerUrl("192.168.1.9:3030")
        updatePairingCode("abcd2345")
        updateCertSha256("cd".repeat(32))
    }

    // Review finding: the hub's check of server A finished after pairing B had
    // started, so a failed pairing's "Try again" re-checked A instead.
    @Test
    fun `a check that finishes after pairing started is ignored`() = runTest {
        val repo = Repo(server, offline())
        repo.healthGate = CompletableDeferred()
        val vm = ConnectionViewModel(repo, noQrDecoder)
        assertTrue(vm.uiState.value.checkingActiveServer)

        repo.pairResult = Result.Error(IllegalStateException("401"), "Invalid or expired pairing code")
        vm.fillManualForm()
        vm.connectManually()
        assertFalse(vm.uiState.value.checkingActiveServer)
        repo.healthGate!!.complete(Unit)

        assertEquals("Invalid or expired pairing code", vm.uiState.value.errorMessage)
        assertFalse(vm.uiState.value.activeServerOffline)

        repo.healthGate = null
        vm.retryConnection()
        assertEquals(1, repo.healthChecks)
        assertEquals(ConnectionState.Disconnected, vm.uiState.value.connectionState)
    }

    @Test
    fun `a reachable check finishing during pairing does not replace its result`() = runTest {
        val repo = Repo(server, Result.Success(true))
        repo.healthGate = CompletableDeferred()
        val vm = ConnectionViewModel(repo, noQrDecoder)

        repo.pairGate = CompletableDeferred()
        repo.pairResult = Result.Error(IllegalStateException("401"), "Invalid or expired pairing code")
        vm.fillManualForm()
        vm.connectManually()
        repo.healthGate!!.complete(Unit)
        assertEquals(ConnectionState.Connecting, vm.uiState.value.connectionState)

        repo.pairGate!!.complete(Unit)
        assertTrue(vm.uiState.value.connectionState is ConnectionState.Error)
        assertEquals(1, repo.pairCalls)
    }

    @Test
    fun `explicit disconnect still deactivates`() = runTest {
        val repo = Repo(server, Result.Success(true))
        val vm = ConnectionViewModel(repo, noQrDecoder)
        vm.disconnectServer()
        assertEquals(listOf(server.id), repo.deactivated)
    }
}

/** No test here scans a QR code. */
private val noQrDecoder = PairingQrDecoder { null }
