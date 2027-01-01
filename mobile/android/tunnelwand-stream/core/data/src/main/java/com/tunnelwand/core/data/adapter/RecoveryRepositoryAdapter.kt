package com.tunnelwand.core.data.adapter

import com.tunnelwand.core.domain.port.RecoveryRepository
import com.tunnelwand.core.model.PendingRecoveryChallenge
import com.tunnelwand.core.network.api.RecoveryApi
import com.tunnelwand.core.network.dto.ApproveRecoveryRequest
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RecoveryRepositoryAdapter @Inject constructor(
    private val api: RecoveryApi,
) : RecoveryRepository {

    override suspend fun pendingChallenges(): List<PendingRecoveryChallenge> =
        api.getChallenges().challenges.map {
            PendingRecoveryChallenge(
                challengeId = it.challengeId,
                code = it.code,
                expiresAt = it.expiresAt,
            )
        }

    override suspend fun approve(challengeId: String) {
        api.approve(ApproveRecoveryRequest(challengeId))
    }
}
