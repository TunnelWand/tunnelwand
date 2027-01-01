package com.tunnelwand.core.network.api

import com.tunnelwand.core.network.dto.ClipDto
import com.tunnelwand.core.network.dto.CreateClipRequest
import com.tunnelwand.core.network.dto.DeleteClipResponse
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

interface ClipsApi {

    @GET("api/v1/clips")
    suspend fun listClips(): List<ClipDto>

    @POST("api/v1/clips")
    suspend fun createClip(@Body request: CreateClipRequest): ClipDto

    @DELETE("api/v1/clips/{id}")
    suspend fun deleteClip(@Path("id") id: Long): DeleteClipResponse
}
