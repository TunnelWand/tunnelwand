package com.tunnelwand.feature.connection

import com.tunnelwand.core.domain.port.PairingQrDecoder
import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.ServerRepository
import com.tunnelwand.core.model.ConnectionState
import com.tunnelwand.core.model.Server
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectionViewModelManualConnectTest {

    private val fingerprint = "ab".repeat(32)

    @Before fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private class PairingRepo(var result: Result<Server>) : ServerRepository {
        var gate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
        var calls = 0
        var host: String? = null
        var port: Int? = null
        var code: String? = null
        var cert: String? = null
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
            host: String, port: Int, pairingCode: String, certSha256: String?,
        ): Result<Server> {
            calls++
            this.host = host; this.port = port; code = pairingCode; cert = certSha256
            gate?.await()
            return result
        }
        override suspend fun checkServerHealth(server: Server) = Result.Success(true)
    }

    private val server = Server(id = "s", name = "pc", host = "192.168.1.5", port = 3030, isPaired = true)

    private fun filled(repo: PairingRepo, url: String = "192.168.1.5", code: String = "abcd2345", cert: String = fingerprint) =
        ConnectionViewModel(repo, noQrDecoder).also {
            it.updateServerUrl(url); it.updatePairingCode(code); it.updateCertSha256(cert)
        }

    @Test
    fun `manual connect pairs with parsed host port code and fingerprint`() = runTest {
        val repo = PairingRepo(Result.Success(server))
        val vm = filled(repo, url = "192.168.1.5:5697")
        vm.connectManually()
        assertEquals(1, repo.calls)
        assertEquals("192.168.1.5", repo.host)
        assertEquals(5697, repo.port)
        assertEquals("abcd2345", repo.code)
        assertEquals(fingerprint, repo.cert)
        assertTrue(vm.uiState.value.connectionState is ConnectionState.Connected)
    }

    @Test
    fun `manual connect defaults port to 3030`() = runTest {
        val repo = PairingRepo(Result.Success(server))
        filled(repo).connectManually()
        assertEquals(3030, repo.port)
    }

    @Test
    fun `manual connect without fingerprint errors and does not pair`() = runTest {
        val repo = PairingRepo(Result.Success(server))
        val vm = filled(repo, cert = "")
        vm.connectManually()
        assertEquals(0, repo.calls)
        assertTrue(vm.uiState.value.connectionState is ConnectionState.Error)
        assertNotNull(vm.uiState.value.errorMessage)
    }

    @Test
    fun `manual connect rejects bad address and bad code`() = runTest {
        val repo = PairingRepo(Result.Success(server))
        filled(repo, url = "host:notaport").also { it.connectManually() }
        filled(repo, code = "123").also { it.connectManually() }
        assertEquals(0, repo.calls)
    }

    @Test
    fun `manual connect surfaces pairing failure`() = runTest {
        val repo = PairingRepo(Result.Error(IllegalStateException("x"), "Invalid or expired code"))
        val vm = filled(repo)
        vm.connectManually()
        val state = vm.uiState.value.connectionState
        assertTrue(state is ConnectionState.Error)
    }

    @Test
    fun `pairing failure shows the user-facing message not the exception text`() = runTest {
        val repo = PairingRepo(Result.Error(IllegalStateException("technical"), "Invalid or expired code"))
        val vm = filled(repo)
        vm.connectManually()
        assertEquals("Invalid or expired code", vm.uiState.value.errorMessage)
    }

    // Seen on the emulator: a burst of taps after success sent the used code
    // again and the hub swapped "connected" for "invalid or expired code".
    @Test
    fun `connect after a successful pairing is ignored`() = runTest {
        val repo = PairingRepo(Result.Success(server))
        val vm = filled(repo)
        vm.connectManually()
        repo.result = Result.Error(IllegalStateException("401"), "Invalid or expired pairing code")
        vm.connectManually()
        vm.connectManually()
        vm.connectFromQr("""{"host":"192.168.1.5","port":3030,"pairing_code":"ABCD-2345","cert_sha256":"$fingerprint"}""")
        assertEquals(1, repo.calls)
        assertTrue(vm.uiState.value.connectionState is ConnectionState.Connected)
        assertNull(vm.uiState.value.errorMessage)
    }

    @Test
    fun `busy covers pairing and success but not errors`() = runTest {
        val repo = PairingRepo(Result.Success(server))
        repo.gate = kotlinx.coroutines.CompletableDeferred()
        val vm = filled(repo)
        assertFalse(vm.uiState.value.isBusy)
        vm.connectManually()
        assertTrue(vm.uiState.value.isBusy)
        repo.gate!!.complete(Unit)
        assertTrue(vm.uiState.value.isBusy)

        val failing = filled(PairingRepo(Result.Error(IllegalStateException("x"), "nope")))
        failing.connectManually()
        assertFalse(failing.uiState.value.isBusy)
    }

    @Test
    fun `dismissError clears the error so the hub does not reopen the error screen`() = runTest {
        val repo = PairingRepo(Result.Error(IllegalStateException("x"), "Invalid or expired pairing code"))
        val vm = filled(repo)
        vm.connectManually()
        assertTrue(vm.uiState.value.connectionState is ConnectionState.Error)

        vm.dismissError()

        assertEquals(ConnectionState.Disconnected, vm.uiState.value.connectionState)
        assertNull(vm.uiState.value.errorMessage)
        // And the form works again.
        repo.result = Result.Success(server)
        vm.connectManually()
        assertEquals(2, repo.calls)
    }

    @Test
    fun `manual connect refuses a host that would break the URL`() = runTest {
        val repo = PairingRepo(Result.Success(server))
        val vm = filled(repo, url = "10.0.2.2[:38444")
        vm.connectManually()
        assertEquals(0, repo.calls)
        assertTrue(vm.uiState.value.connectionState is ConnectionState.Error)
    }

    @Test
    fun `manual connect accepts the fingerprint as the desktop groups it`() = runTest {
        val repo = PairingRepo(Result.Success(server))
        val grouped = fingerprint.uppercase().chunked(4).joinToString(" ")
        filled(repo, cert = grouped).connectManually()
        assertEquals(1, repo.calls)
    }

    @Test
    fun `second connect while pairing is in flight is ignored`() = runTest {
        val repo = PairingRepo(Result.Success(server))
        repo.gate = kotlinx.coroutines.CompletableDeferred()
        val vm = filled(repo)
        vm.connectManually()
        vm.connectManually()
        repo.gate!!.complete(Unit)
        assertEquals(1, repo.calls)
        assertTrue(vm.uiState.value.connectionState is ConnectionState.Connected)
    }
}

/** No test here scans a QR code. */
private val noQrDecoder = PairingQrDecoder { null }
