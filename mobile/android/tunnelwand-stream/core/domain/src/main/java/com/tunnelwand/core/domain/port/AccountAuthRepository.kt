package com.tunnelwand.core.domain.port

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.model.AccountSession
import com.tunnelwand.core.model.GoogleSignInChallenge
import kotlinx.coroutines.flow.StateFlow

interface AccountAuthRepository {
    val session: StateFlow<AccountSession?>

    suspend fun signIn(email: String, password: String): Result<AccountSession>

    suspend fun createAccount(
        email: String,
        username: String,
        password: String,
    ): Result<AccountSession>

    suspend fun startGoogleSignIn(): Result<GoogleSignInChallenge>

    /** Signs in with the ID token Google issued for [nonce]. */
    suspend fun signInWithGoogle(idToken: String, nonce: String): Result<AccountSession>

    /** Asks the account server to email a password reset link. */
    suspend fun requestPasswordReset(email: String): Result<Unit>

    fun signOut()
}
