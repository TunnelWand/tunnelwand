package com.tunnelwand.core.model

data class ChatDevice(
    val deviceId: String,
    val deviceName: String,
    val lastMessage: String? = null,
    val unreadCount: Long = 0,
    val isOnline: Boolean = false,
)

data class ChatMessage(
    val id: Long,
    val deviceId: String,
    val deviceName: String,
    val direction: String,
    val content: String,
    val fileName: String? = null,
    val fileSize: Long? = null,
    val createdAt: String,
)
