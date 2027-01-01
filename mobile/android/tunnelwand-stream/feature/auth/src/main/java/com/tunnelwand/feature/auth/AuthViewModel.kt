package com.tunnelwand.feature.auth

import com.tunnelwand.core.common.runCatchingCancellable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.AccountAuthRepository
import com.tunnelwand.core.model.GoogleSignInChallenge
import com.tunnelwand.core.domain.port.ServerRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AuthUiState(
    val email: String = "",
    val password: String = "",
    val username: String = "",
    val confirmPassword: String = "",
    val isLoading: Boolean = false,
    val error: String? = null,
    val isPasswordVisible: Boolean = false,
    val isConfirmPasswordVisible: Boolean = false,
    val isSignedIn: Boolean = false,
    /** What signing in did to an account that already had the address. */
    val notice: String? = null,
    val isAccountCreated: Boolean = false,
    val isResetLinkSent: Boolean = false,
    val isSkipped: Boolean = false,
    val hasPairedServer: Boolean = false,
) {
    val emailError: String?
        get() = when {
            email.isEmpty() -> null
            !email.matches(Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")) ->
                "Please enter a valid email address"
            else -> null
        }

    val passwordError: String?
        get() = when {
            password.isEmpty() -> null
            password.length < 8 -> "Password must be at least 8 characters"
            else -> null
        }

    val usernameError: String?
        get() = when {
            username.isEmpty() -> null
            username.length < 3 -> "Username must be at least 3 characters"
            !username.matches(Regex("^[a-zA-Z0-9_]+$")) ->
                "Username can only contain letters, numbers, and underscores"
            else -> null
        }

    val confirmPasswordError: String?
        get() = when {
            confirmPassword.isEmpty() -> null
            confirmPassword != password -> "Passwords do not match"
            else -> null
        }

    val isSignInFormValid: Boolean
        get() = email.isNotEmpty() && password.isNotEmpty() &&
                emailError == null && passwordError == null

    val isCreateAccountFormValid: Boolean
        get() = username.isNotEmpty() && email.isNotEmpty() &&
                password.isNotEmpty() && confirmPassword.isNotEmpty() &&
                usernameError == null && emailError == null &&
                passwordError == null && confirmPasswordError == null

    val isForgotPasswordFormValid: Boolean
        get() = email.isNotEmpty() && emailError == null
}

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val accountAuthRepository: AccountAuthRepository,
    private val serverRepository: ServerRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    fun updateEmail(value: String) {
        _uiState.update { it.copy(email = value, error = null, isResetLinkSent = false) }
    }

    fun updatePassword(value: String) {
        _uiState.update { it.copy(password = value, error = null) }
    }

    fun updateUsername(value: String) {
        _uiState.update { it.copy(username = value, error = null) }
    }

    fun updateConfirmPassword(value: String) {
        _uiState.update { it.copy(confirmPassword = value, error = null) }
    }

    fun togglePasswordVisibility() {
        _uiState.update { it.copy(isPasswordVisible = !it.isPasswordVisible) }
    }

    fun toggleConfirmPasswordVisibility() {
        _uiState.update { it.copy(isConfirmPasswordVisible = !it.isConfirmPasswordVisible) }
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }

    fun showError(message: String) {
        _uiState.update { it.copy(isLoading = false, error = message) }
    }

    fun resetState() {
        _uiState.value = AuthUiState()
    }

    fun signIn() {
        val state = _uiState.value
        if (!state.isSignInFormValid) {
            _uiState.update { it.copy(error = "Please fill in all fields correctly") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            when (val result = accountAuthRepository.signIn(state.email, state.password)) {
                is Result.Success -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isSignedIn = true,
                            hasPairedServer = hasPairedServer(),
                        )
                    }
                }
                is Result.Error -> {
                    _uiState.update {
                        it.copy(isLoading = false, error = result.message ?: "Sign in failed")
                    }
                }
                Result.Loading -> Unit
            }
        }
    }

    fun createAccount() {
        val state = _uiState.value
        if (!state.isCreateAccountFormValid) {
            _uiState.update { it.copy(error = "Please fill in all fields correctly") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            when (
                val result = accountAuthRepository.createAccount(
                    email = state.email,
                    username = state.username,
                    password = state.password,
                )
            ) {
                is Result.Success -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isAccountCreated = true,
                            hasPairedServer = hasPairedServer(),
                        )
                    }
                }
                is Result.Error -> {
                    _uiState.update {
                        it.copy(isLoading = false, error = result.message ?: "Account creation failed")
                    }
                }
                Result.Loading -> Unit
            }
        }
    }

    // Google sign-in is split in three because the screen, which has the
    // Activity that Credential Manager needs, does the middle step.

    /** Returns null, with the reason in the state, if it cannot be started. */
    suspend fun startGoogleSignIn(): GoogleSignInChallenge? {
        _uiState.update { it.copy(isLoading = true, error = null) }
        return when (val result = accountAuthRepository.startGoogleSignIn()) {
            is Result.Success -> result.data
            is Result.Error -> {
                endGoogleSignIn(result.message ?: "Google sign-in failed")
                null
            }
            Result.Loading -> null
        }
    }

    fun signInWithGoogle(idToken: String, nonce: String) {
        viewModelScope.launch {
            when (val result = accountAuthRepository.signInWithGoogle(idToken, nonce)) {
                is Result.Success -> {
                    val paired = hasPairedServer()
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isSignedIn = true,
                            notice = result.data.notice,
                            hasPairedServer = paired,
                        )
                    }
                }
                is Result.Error -> endGoogleSignIn(result.message ?: "Google sign-in failed")
                Result.Loading -> Unit
            }
        }
    }

    /** Google gave no token. [error] is null when the person just backed out. */
    fun endGoogleSignIn(error: String?) {
        _uiState.update { it.copy(isLoading = false, error = error) }
    }

    fun forgotPassword() {
        val state = _uiState.value
        if (!state.isForgotPasswordFormValid) {
            _uiState.update { it.copy(error = "Please enter a valid email address") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null, isResetLinkSent = false) }
            when (val result = accountAuthRepository.requestPasswordReset(state.email)) {
                is Result.Success -> {
                    _uiState.update { it.copy(isLoading = false, isResetLinkSent = true) }
                }
                is Result.Error -> {
                    _uiState.update {
                        it.copy(isLoading = false, error = result.message ?: "Could not send the reset link")
                    }
                }
                Result.Loading -> Unit
            }
        }
    }

    fun skipLogin() {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSkipped = true,
                    hasPairedServer = hasPairedServer(),
                )
            }
        }
    }

    /** An unreadable database reads as "not paired", which leads to pairing again. */
    private suspend fun hasPairedServer(): Boolean =
        runCatchingCancellable { serverRepository.hasPairedServer() }.getOrDefault(false)
}
