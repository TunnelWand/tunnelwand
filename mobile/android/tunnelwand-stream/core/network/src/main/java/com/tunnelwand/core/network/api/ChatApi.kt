package com.tunnelwand.core.network.api

import com.tunnelwand.core.network.dto.ChatDeviceDto
import com.tunnelwand.core.network.dto.ChatMessageDto
import com.tunnelwand.core.network.dto.SendChatMessageRequest
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

interface ChatApi {

    @GET("api/v1/chat/devices")
    suspend fun listDevices(): List<ChatDeviceDto>

    @GET("api/v1/chat/messages")
    suspend fun getMessages(
        @Query("device_id") deviceId: String,
        @Query("limit") limit: Int? = null,
    ): List<ChatMessageDto>

    @POST("api/v1/chat/send")
    suspend fun sendMessage(@Body request: SendChatMessageRequest): ChatMessageDto
}
