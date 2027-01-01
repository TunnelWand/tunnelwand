package com.tunnelwand.core.data.adapter

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.AccountAuthRepository
import com.tunnelwand.core.model.AccountSession
import com.tunnelwand.core.model.GoogleSignInChallenge
import com.tunnelwand.core.network.api.AccountApi
import com.tunnelwand.core.network.dto.AccountAuthData
import com.tunnelwand.core.network.dto.ForgotPasswordRequest
import com.tunnelwand.core.network.dto.GoogleAuthRequest
import com.tunnelwand.core.network.dto.GoogleNonceRequest
import com.tunnelwand.core.network.dto.LoginRequest
import com.tunnelwand.core.network.dto.SignupRequest
import com.tunnelwand.core.network.safeApiCall
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@Singleton
class AccountAuthRepositoryAdapter @Inject constructor(
    private val accountApi: AccountApi,
) : AccountAuthRepository {

    private val _session = MutableStateFlow<AccountSession?>(null)
    override val session: StateFlow<AccountSession?> = _session.asStateFlow()

    override suspend fun signIn(email: String, password: String): Result<AccountSession> {
        return authenticate {
            accountApi.login(
                url = endpoint("api/v1/auth/login"),
                request = LoginRequest(email = email.trim(), password = password),
            ).data ?: error("Login response did not include session data")
        }
    }

    override suspend fun createAccount(
        email: String,
        username: String,
        password: String,
    ): Result<AccountSession> {
        return authenticate {
            accountApi.signup(
                url = endpoint("api/v1/auth/signup"),
                request = SignupRequest(
                    email = email.trim(),
                    username = username.trim(),
                    password = password,
                ),
            ).data ?: error("Signup response did not include session data")
        }
    }

    override suspend fun startGoogleSignIn(): Result<GoogleSignInChallenge> {
        return safeApiCall {
            val challenge = accountApi.googleNonce(
                url = endpoint("api/v1/auth/social/google/nonce"),
                request = GoogleNonceRequest(),
            ).data ?: error("The server did not start a Google sign-in")
            GoogleSignInChallenge(clientId = challenge.clientId, nonce = challenge.nonce)
        }
    }

    override suspend fun signInWithGoogle(idToken: String, nonce: String): Result<AccountSession> {
        return authenticate {
            accountApi.googleSignIn(
                url = endpoint("api/v1/auth/social/google"),
                request = GoogleAuthRequest(idToken = idToken, nonce = nonce),
            ).data ?: error("Google sign-in response did not include session data")
        }
    }

    override suspend fun requestPasswordReset(email: String): Result<Unit> {
        return safeApiCall {
            accountApi.forgotPassword(
                url = endpoint("api/v1/auth/forgot-password"),
                request = ForgotPasswordRequest(email.trim()),
            )
            Unit
        }
    }

    override fun signOut() {
        _session.value = null
    }

    private suspend fun authenticate(call: suspend () -> AccountAuthData): Result<AccountSession> {
        return when (val result = safeApiCall { call().toSession() }) {
            is Result.Success -> {
                _session.value = result.data
                result
            }
            is Result.Error -> result
            Result.Loading -> result
        }
    }

    private fun AccountAuthData.toSession(): AccountSession {
        return AccountSession(
            token = token,
            refreshToken = refreshToken,
            email = user?.email,
            username = user?.username,
            notice = notice,
        )
    }

    private fun endpoint(path: String): String {
        return "${DEFAULT_ACCOUNT_BASE_URL.trimEnd('/')}/${path.trimStart('/')}"
    }

    private companion object {
        const val DEFAULT_ACCOUNT_BASE_URL = "http://192.168.0.192:8188"
    }
}
