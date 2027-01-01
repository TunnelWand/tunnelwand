package com.tunnelwand.core.network.api

import com.tunnelwand.core.network.dto.RefreshTokenRequest
import com.tunnelwand.core.network.dto.RefreshTokenResponse
import retrofit2.http.Body
import retrofit2.http.POST

interface RefreshApi {
    @POST("api/v1/auth/refresh")
    suspend fun refresh(@Body request: RefreshTokenRequest): RefreshTokenResponse
}
