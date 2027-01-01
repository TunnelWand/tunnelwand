package com.tunnelwand.core.model

import kotlinx.datetime.Instant
import kotlinx.serialization.Serializable

@Serializable
data class Notification(
    val id: String,
    val title: String,
    val body: String,
    val type: NotificationType = NotificationType.GENERAL,
    val timestamp: Instant,
    val isRead: Boolean = false,
)

@Serializable
enum class NotificationType {
    GENERAL,
    DOWNLOAD_COMPLETE,
    WATCH_INVITE,
    CHAT_MESSAGE,
    SERVER_STATUS,
    TRANSFER_COMPLETE,
}
