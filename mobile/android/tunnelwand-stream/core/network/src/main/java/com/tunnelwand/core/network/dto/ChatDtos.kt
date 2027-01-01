package com.tunnelwand.core.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ChatDeviceDto(
    @SerialName("device_id") val deviceId: String,
    @SerialName("device_name") val deviceName: String,
    @SerialName("last_message") val lastMessage: String? = null,
    @SerialName("unread_count") val unreadCount: Long = 0,
    @SerialName("is_online") val isOnline: Boolean = false,
)

@Serializable
data class ChatMessageDto(
    val id: Long,
    @SerialName("device_id") val deviceId: String,
    @SerialName("device_name") val deviceName: String,
    val direction: String,
    val content: String,
    @SerialName("file_name") val fileName: String? = null,
    @SerialName("file_size") val fileSize: Long? = null,
    @SerialName("created_at") val createdAt: String,
)

@Serializable
data class SendChatMessageRequest(
    @SerialName("device_id") val deviceId: String,
    @SerialName("device_name") val deviceName: String,
    val content: String,
)
