package com.tunnelwand.core.model

data class AccountSession(
    val token: String,
    val refreshToken: String?,
    val email: String?,
    val username: String?,
    val notice: String? = null,
)

/** What Google has to be asked for: the account server's client and nonce. */
data class GoogleSignInChallenge(
    val clientId: String,
    val nonce: String,
)
