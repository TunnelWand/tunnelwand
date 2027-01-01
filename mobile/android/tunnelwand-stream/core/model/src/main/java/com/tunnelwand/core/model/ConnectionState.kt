package com.tunnelwand.core.model

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data object Connecting : ConnectionState
    data class Connected(val server: Server) : ConnectionState
    data class Error(val message: String, val cause: Throwable? = null) : ConnectionState
}
