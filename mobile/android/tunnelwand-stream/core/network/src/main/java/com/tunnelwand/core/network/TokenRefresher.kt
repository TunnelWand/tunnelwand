package com.tunnelwand.core.network

/** Outcome of trying to rotate the access token. */
sealed interface TokenRefresh {
    data class Refreshed(val token: String) : TokenRefresh

    /** The desktop refused the session (or there is none): pair again. */
    data object Rejected : TokenRefresh

    /** The desktop could not be asked; the session may well still be good. */
    data object Unavailable : TokenRefresh
}

/**
 * Synchronous bridge used by OkHttp interceptors to rotate expired desktop
 * access tokens without coupling the network module to persistence details.
 */
interface TokenRefresher {
    fun refreshAccessToken(): TokenRefresh
    fun onRefreshFailed()
}
