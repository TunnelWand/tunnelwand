package com.tunnelwand.feature.onboarding

import com.tunnelwand.core.domain.port.PairingQrDecoder
import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.ServerRepository
import com.tunnelwand.core.domain.port.SettingsRepository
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
import java.lang.reflect.Proxy

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingViewModelTest {

    private val fingerprint = "cd".repeat(32)
    private val server = Server(id = "s", name = "pc", host = "10.0.0.2", port = 3030, isPaired = true)

    @Before fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private class Repo(var result: Result<Server>) : ServerRepository {
        var calls = 0
        var port: Int? = null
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
        ): Result<Server> { calls++; this.port = port; cert = certSha256; return result }
        override suspend fun checkServerHealth(server: Server) = Result.Success(true)
    }

    private val settings: SettingsRepository = Proxy.newProxyInstance(
        SettingsRepository::class.java.classLoader, arrayOf(SettingsRepository::class.java),
    ) { _, _, _ -> null } as SettingsRepository

    private fun vm(repo: Repo) = OnboardingViewModel(settings, repo, noQrDecoder)

    @Test
    fun `manual pairing succeeds with fingerprint`() = runTest {
        val repo = Repo(Result.Success(server))
        val vm = vm(repo)
        vm.updateServerUrl("10.0.0.2:4000")
        vm.updatePairingCode("ABCD-2345")
        vm.updateCertSha256(fingerprint)
        vm.connectToServer()
        assertEquals(4000, repo.port)
        assertEquals(fingerprint, repo.cert)
        assertNotNull(vm.uiState.value.connectedServer)
        assertNull(vm.uiState.value.connectionError)
    }

    @Test
    fun `manual pairing without fingerprint shows error and does not call repository`() = runTest {
        val repo = Repo(Result.Success(server))
        val vm = vm(repo)
        vm.updateServerUrl("10.0.0.2")
        vm.updatePairingCode("ABCD-2345")
        vm.connectToServer()
        assertEquals(0, repo.calls)
        assertNotNull(vm.uiState.value.connectionError)
    }

    @Test
    fun `connect after a successful pairing does not send the used code again`() = runTest {
        val repo = Repo(Result.Success(server))
        val vm = vm(repo)
        vm.updateServerUrl("10.0.0.2")
        vm.updatePairingCode("ABCD-2345")
        vm.updateCertSha256(fingerprint)
        vm.connectToServer()
        repo.result = Result.Error(IllegalStateException("401"), "Invalid or expired pairing code")

        vm.connectToServer()
        vm.connectToServer()

        assertEquals(1, repo.calls)
        assertTrue(vm.uiState.value.isBusy)
        assertNotNull(vm.uiState.value.connectedServer)
        assertNull(vm.uiState.value.connectionError)
    }

    @Test
    fun `the desktop's grouped fingerprint pairs`() = runTest {
        val repo = Repo(Result.Success(server))
        val vm = vm(repo)
        vm.updateServerUrl("10.0.0.2:3030")
        vm.updatePairingCode("ABCD-2345")
        vm.updateCertSha256(fingerprint.uppercase().chunked(4).joinToString(" "))
        vm.connectToServer()
        assertEquals(1, repo.calls)
        assertNotNull(vm.uiState.value.connectedServer)
    }

    @Test
    fun `a host that would break the URL is refused before pairing`() = runTest {
        val repo = Repo(Result.Success(server))
        val vm = vm(repo)
        vm.updateServerUrl("10.0.2.2[:38444")
        vm.updatePairingCode("ABCD-2345")
        vm.updateCertSha256(fingerprint)
        vm.connectToServer()
        assertEquals(0, repo.calls)
        assertNotNull(vm.uiState.value.connectionError)
        assertFalse(vm.uiState.value.isBusy)
    }

    @Test
    fun `dismissError gives the next screen a clean start`() = runTest {
        val repo = Repo(Result.Success(server))
        val vm = vm(repo)
        vm.updateServerUrl("10.0.0.2")
        vm.connectToServer() // no fingerprint: error
        assertNotNull(vm.uiState.value.connectionError)

        vm.dismissError()

        assertNull(vm.uiState.value.connectionError)
        assertEquals("10.0.0.2", vm.uiState.value.serverUrl)
    }

    @Test
    fun `failed pairing sets error that dismissError clears and allows retry`() = runTest {
        val repo = Repo(Result.Error(IllegalStateException("x"), "Invalid or expired code"))
        val vm = vm(repo)
        vm.updateServerUrl("10.0.0.2")
        vm.updatePairingCode("ABCD-2345")
        vm.updateCertSha256(fingerprint)
        vm.connectToServer()
        assertEquals("Invalid or expired code", vm.uiState.value.connectionError)
        assertEquals(false, vm.uiState.value.isConnecting)

        vm.dismissError()
        assertNull(vm.uiState.value.connectionError)

        repo.result = Result.Success(server)
        vm.connectToServer()
        assertEquals(2, repo.calls)
        assertNotNull(vm.uiState.value.connectedServer)
    }
}

/** No test here scans a QR code. */
private val noQrDecoder = PairingQrDecoder { null }
