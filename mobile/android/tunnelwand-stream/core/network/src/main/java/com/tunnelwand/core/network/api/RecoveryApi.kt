package com.tunnelwand.core.network.api

import com.tunnelwand.core.network.dto.ApproveRecoveryRequest
import com.tunnelwand.core.network.dto.ApproveRecoveryResponse
import com.tunnelwand.core.network.dto.RecoveryChallengesResponse
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST

interface RecoveryApi {

    @GET("api/v1/recovery/challenges")
    suspend fun getChallenges(): RecoveryChallengesResponse

    @POST("api/v1/recovery/approve")
    suspend fun approve(@Body request: ApproveRecoveryRequest): ApproveRecoveryResponse
}
