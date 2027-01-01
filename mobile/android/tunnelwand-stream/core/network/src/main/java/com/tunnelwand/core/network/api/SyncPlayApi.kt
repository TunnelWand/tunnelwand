package com.tunnelwand.core.network.api

import com.tunnelwand.core.network.dto.CreateSyncPlaySessionRequest
import com.tunnelwand.core.network.dto.JoinSyncPlaySessionRequest
import com.tunnelwand.core.network.dto.LinkedDeviceDto
import com.tunnelwand.core.network.dto.SendSyncPlayMessageRequest
import com.tunnelwand.core.network.dto.SyncPlayMessageDto
import com.tunnelwand.core.network.dto.SetHostOnlyControlRequest
import com.tunnelwand.core.network.dto.SyncPlaySessionDto
import com.tunnelwand.core.network.dto.UpdateSyncPlayVideoRequest
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

interface SyncPlayApi {

    @GET("api/v1/syncplay/sessions")
    suspend fun listSessions(): List<SyncPlaySessionDto>

    @GET("api/v1/syncplay/sessions/{id}")
    suspend fun getSession(@Path("id") id: String): SyncPlaySessionDto

    @POST("api/v1/syncplay/sessions")
    suspend fun createSession(@Body request: CreateSyncPlaySessionRequest): SyncPlaySessionDto

    @POST("api/v1/syncplay/join")
    suspend fun joinSession(@Body request: JoinSyncPlaySessionRequest): SyncPlaySessionDto

    @POST("api/v1/syncplay/sessions/{id}/leave")
    suspend fun leaveSession(@Path("id") id: String)

    /** Host-only: change whether only the host may drive playback. */
    @POST("api/v1/syncplay/sessions/{id}/control")
    suspend fun setHostOnlyControl(
        @Path("id") id: String,
        @Body body: SetHostOnlyControlRequest,
    ): SyncPlaySessionDto

    /** Host-only: repoint a live session at a different video. */
    @POST("api/v1/syncplay/sessions/{id}/video")
    suspend fun updateSessionVideo(
        @Path("id") id: String,
        @Body body: UpdateSyncPlayVideoRequest,
    ): SyncPlaySessionDto

    @GET("api/v1/syncplay/devices")
    suspend fun listLinkedDevices(): List<LinkedDeviceDto>

    @GET("api/v1/syncplay/sessions/{id}/messages")
    suspend fun listMessages(@Path("id") id: String): List<SyncPlayMessageDto>

    @POST("api/v1/syncplay/sessions/{id}/messages")
    suspend fun sendMessage(
        @Path("id") id: String,
        @Body request: SendSyncPlayMessageRequest,
    ): SyncPlayMessageDto
}
