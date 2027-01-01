package com.tunnelwand.core.model

/** An account recovery request waiting for this device's approval. */
data class PendingRecoveryChallenge(
    val challengeId: String,
    val code: String,
    val expiresAt: Long,
)
