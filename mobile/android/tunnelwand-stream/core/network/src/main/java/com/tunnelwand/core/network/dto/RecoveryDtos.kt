package com.tunnelwand.core.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class RecoveryChallengesResponse(
    @SerialName("challenges")
    val challenges: List<PendingRecoveryChallengeDto> = emptyList(),
)

@Serializable
data class PendingRecoveryChallengeDto(
    @SerialName("challenge_id")
    val challengeId: String,
    @SerialName("code")
    val code: String,
    @SerialName("expires_at")
    val expiresAt: Long,
)

@Serializable
data class ApproveRecoveryRequest(
    @SerialName("challenge_id")
    val challengeId: String,
)

@Serializable
data class ApproveRecoveryResponse(
    @SerialName("success")
    val success: Boolean,
    @SerialName("message")
    val message: String? = null,
)
