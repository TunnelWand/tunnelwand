package com.tunnelwand.core.network.api

import com.tunnelwand.core.network.dto.NotificationDto
import com.tunnelwand.core.network.dto.NotificationsAckResponse
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST

interface NotificationsApi {

    @GET("api/v1/notifications")
    suspend fun listNotifications(): List<NotificationDto>

    @POST("api/v1/notifications/read")
    suspend fun markAllRead(): NotificationsAckResponse

    @DELETE("api/v1/notifications")
    suspend fun clearAll(): NotificationsAckResponse
}
