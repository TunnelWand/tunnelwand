package com.tunnelwand.core.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class NotificationDto(
    val id: String,
    @SerialName("icon_type") val iconType: String,
    val title: String,
    val body: String,
    val read: Boolean,
    @SerialName("created_at") val createdAt: String,
)

@Serializable
data class NotificationsAckResponse(
    @SerialName("marked_read") val markedRead: Boolean? = null,
    val cleared: Boolean? = null,
)
