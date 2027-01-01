package com.tunnelwand.feature.auth

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.AccountAuthRepository
import com.tunnelwand.core.model.AccountSession
import com.tunnelwand.core.model.GoogleSignInChallenge
import com.tunnelwand.core.domain.port.ServerRepository
import com.tunnelwand.core.model.Server
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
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

private val CHALLENGE = GoogleSignInChallenge(clientId = "client", nonce = "nonce")

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelStateTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before fun setup() { Dispatchers.setMain(testDispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private fun vm(
        authResult: Result<AccountSession> = Result.Success(
            AccountSession("token", "refresh", "e@x.com", "user"),
        ),
        hasPaired: Boolean = false,
        resetResult: Result<Unit> = Result.Success(Unit),
        challengeResult: Result<GoogleSignInChallenge> = Result.Success(CHALLENGE),
    ) = AuthViewModel(
        accountAuthRepository = FakeAccountAuthRepository(authResult, resetResult, challengeResult),
        serverRepository = FakeServerRepository(hasPaired),
    )

    @Test
    fun `updateEmail stores value and clears error`() = runTest {
        val v = vm()
        v.showError("nope")
        v.updateEmail("user@example.com")
        val s = v.uiState.value
        assertEquals("user@example.com", s.email)
        assertNull(s.error)
    }

    @Test
    fun `updatePassword stores value and clears error`() = runTest {
        val v = vm()
        v.showError("nope")
        v.updatePassword("secret123")
        assertEquals("secret123", v.uiState.value.password)
        assertNull(v.uiState.value.error)
    }

    @Test
    fun `togglePasswordVisibility flips the flag`() = runTest {
        val v = vm()
        val initial = v.uiState.value.isPasswordVisible
        v.togglePasswordVisibility()
        assertEquals(!initial, v.uiState.value.isPasswordVisible)
        v.togglePasswordVisibility()
        assertEquals(initial, v.uiState.value.isPasswordVisible)
    }

    @Test
    fun `toggleConfirmPasswordVisibility flips the flag`() = runTest {
        val v = vm()
        val initial = v.uiState.value.isConfirmPasswordVisible
        v.toggleConfirmPasswordVisibility()
        assertEquals(!initial, v.uiState.value.isConfirmPasswordVisible)
    }

    @Test
    fun `clearError nulls the error`() = runTest {
        val v = vm()
        v.showError("boom")
        assertNotNull(v.uiState.value.error)
        v.clearError()
        assertNull(v.uiState.value.error)
    }

    @Test
    fun `resetState returns to defaults`() = runTest {
        val v = vm()
        v.updateEmail("x@y.com")
        v.updatePassword("p")
        v.updateUsername("user")
        v.resetState()
        val s = v.uiState.value
        assertEquals("", s.email)
        assertEquals("", s.password)
        assertEquals("", s.username)
        assertNull(s.error)
    }

    @Test
    fun `signIn success sets isSignedIn and propagates hasPairedServer`() = runTest {
        val v = vm(hasPaired = true)
        v.updateEmail("user@example.com")
        v.updatePassword("secret12") // >=8 chars to pass passwordError check
        v.signIn()
        advanceUntilIdle()

        val s = v.uiState.value
        assertTrue(s.isSignedIn)
        assertTrue(s.hasPairedServer)
        assertFalse(s.isLoading)
    }

    @Test
    fun `signIn error sets error and clears isLoading`() = runTest {
        val v = vm(authResult = Result.Error(RuntimeException("x"), "bad creds"))
        v.updateEmail("user@example.com")
        v.updatePassword("wrongpw1") // >=8 chars to reach the repo call
        v.signIn()
        advanceUntilIdle()

        val s = v.uiState.value
        assertFalse(s.isSignedIn)
        assertFalse(s.isLoading)
        assertEquals("bad creds", s.error)
    }

    @Test
    fun `signIn with invalid form short-circuits with form error`() = runTest {
        val v = vm()
        v.updateEmail("not-an-email")
        v.updatePassword("short")
        v.signIn()
        advanceUntilIdle()

        val s = v.uiState.value
        assertFalse(s.isSignedIn)
        assertEquals("Please fill in all fields correctly", s.error)
    }

    @Test
    fun `forgotPassword reports that the link was requested until the email changes`() = runTest {
        val v = vm()
        v.updateEmail("user@example.com")
        v.forgotPassword()
        advanceUntilIdle()

        assertTrue(v.uiState.value.isResetLinkSent)
        assertFalse(v.uiState.value.isLoading)
        assertNull(v.uiState.value.error)

        v.updateEmail("other@example.com")
        assertFalse(v.uiState.value.isResetLinkSent)
    }

    @Test
    fun `forgotPassword shows the server's error`() = runTest {
        val v = vm(resetResult = Result.Error(RuntimeException("x"), "Too many attempts"))
        v.updateEmail("user@example.com")
        v.forgotPassword()
        advanceUntilIdle()

        assertFalse(v.uiState.value.isResetLinkSent)
        assertFalse(v.uiState.value.isLoading)
        assertEquals("Too many attempts", v.uiState.value.error)
    }

    @Test
    fun `Google sign-in loads until the token signs in`() = runTest {
        val v = vm(hasPaired = true)
        assertEquals(CHALLENGE, v.startGoogleSignIn())
        assertTrue(v.uiState.value.isLoading)

        v.signInWithGoogle("id-token", CHALLENGE.nonce)
        advanceUntilIdle()

        val s = v.uiState.value
        assertTrue(s.isSignedIn)
        assertTrue(s.hasPairedServer)
        assertFalse(s.isLoading)
        assertNull(s.error)
    }

    @Test
    fun `Google sign-in carries the server's notice`() = runTest {
        val v = vm(
            authResult = Result.Success(
                AccountSession("token", "refresh", "e@x.com", "user", notice = "An earlier account was removed."),
            ),
        )

        v.signInWithGoogle("id-token", CHALLENGE.nonce)
        advanceUntilIdle()

        assertEquals("An earlier account was removed.", v.uiState.value.notice)
    }

    @Test
    fun `Google sign-in shows why the server would not start it`() = runTest {
        val v = vm(challengeResult = Result.Error(RuntimeException("x"), "Not configured"))

        assertNull(v.startGoogleSignIn())

        assertFalse(v.uiState.value.isLoading)
        assertEquals("Not configured", v.uiState.value.error)
    }

    @Test
    fun `Google sign-in shows the server's refusal`() = runTest {
        val v = vm(authResult = Result.Error(RuntimeException("x"), "Account exists"))
        v.startGoogleSignIn()
        v.signInWithGoogle("id-token", CHALLENGE.nonce)
        advanceUntilIdle()

        assertFalse(v.uiState.value.isSignedIn)
        assertFalse(v.uiState.value.isLoading)
        assertEquals("Account exists", v.uiState.value.error)
    }

    @Test
    fun `backing out of Google sign-in leaves no error`() = runTest {
        val v = vm()
        v.startGoogleSignIn()
        v.endGoogleSignIn(null)

        assertFalse(v.uiState.value.isLoading)
        assertNull(v.uiState.value.error)
    }

    @Test
    fun `skipLogin marks state and reflects pairing status`() = runTest {
        val v = vm(hasPaired = false)
        v.skipLogin()
        advanceUntilIdle()

        val s = v.uiState.value
        assertTrue(s.isSkipped)
        assertFalse(s.hasPairedServer)
    }
}

private class FakeAccountAuthRepository(
    private val authResult: Result<AccountSession>,
    private val resetResult: Result<Unit>,
    private val challengeResult: Result<GoogleSignInChallenge>,
) : AccountAuthRepository {
    override val session: StateFlow<AccountSession?> = MutableStateFlow(null)
    override suspend fun signIn(email: String, password: String): Result<AccountSession> =
        authResult
    override suspend fun createAccount(
        email: String,
        username: String,
        password: String,
    ): Result<AccountSession> = authResult
    override suspend fun requestPasswordReset(email: String): Result<Unit> = resetResult
    override suspend fun startGoogleSignIn(): Result<GoogleSignInChallenge> = challengeResult
    override suspend fun signInWithGoogle(idToken: String, nonce: String): Result<AccountSession> =
        authResult
    override fun signOut() {}
}

private class FakeServerRepository(
    private val hasPaired: Boolean,
) : ServerRepository {
    override fun getAllServers() = flowOf(emptyList<Server>())
    override fun observeActiveServer() = flowOf<Server?>(null)
    override suspend fun getServerById(id: String): Server? = null
    override suspend fun getActiveServer(): Server? = null
    override suspend fun hasPairedServer(): Boolean = hasPaired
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
