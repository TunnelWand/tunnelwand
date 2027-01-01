package com.tunnelwand.core.domain.port

import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/** The desktop access token currently in memory. */
interface SessionTokens {
    val token: StateFlow<String?>

    /** Fires when the session could not be refreshed and the user has to pair again. */
    val sessionExpired: SharedFlow<Unit>

    fun getToken(): String?
}

/** Headers that authorize a request to the desktop; empty without a token. */
fun SessionTokens.authorizationHeaders(): Map<String, String> = bearerHeaders(getToken())

fun bearerHeaders(token: String?): Map<String, String> =
    token
        ?.takeIf { it.isNotBlank() }
        ?.let { mapOf("Authorization" to "Bearer $it") }
        ?: emptyMap()
