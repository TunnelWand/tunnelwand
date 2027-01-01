package com.tunnelwand.core.model

data class NotificationEntry(
    val id: String,
    val iconType: String,
    val title: String,
    val body: String,
    val read: Boolean,
    val createdAt: String,
)
