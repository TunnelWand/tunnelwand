package com.tunnelwand.core.network

import com.tunnelwand.core.domain.port.SessionTokens
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages authentication tokens in memory and coordinates with
 * persistent storage (DataStore) for token persistence across sessions.
 */
@Singleton
class TokenManager @Inject constructor() : SessionTokens {

    private val _token = MutableStateFlow<String?>(null)
    override val token: StateFlow<String?> = _token.asStateFlow()

    private val _isAuthenticated = MutableStateFlow(false)
    val isAuthenticated: StateFlow<Boolean> = _isAuthenticated.asStateFlow()

    private val _sessionExpired = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    override val sessionExpired: SharedFlow<Unit> = _sessionExpired.asSharedFlow()

    fun setToken(token: String) {
        _token.value = token
        _isAuthenticated.value = true
    }

    override fun getToken(): String? = _token.value

    fun clearToken() {
        _token.value = null
        _isAuthenticated.value = false
    }

    fun expireSession() {
        clearToken()
        _sessionExpired.tryEmit(Unit)
    }

    fun hasToken(): Boolean = _token.value != null
}
