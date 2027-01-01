package com.tunnelwand.core.domain.port

import com.tunnelwand.core.model.PendingRecoveryChallenge

/** Account recovery requests. Both calls throw when the desktop cannot be asked. */
interface RecoveryRepository {

    suspend fun pendingChallenges(): List<PendingRecoveryChallenge>

    suspend fun approve(challengeId: String)
}
