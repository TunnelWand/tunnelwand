package com.tunnelwand.core.model

import kotlinx.datetime.Instant
import kotlinx.serialization.Serializable

@Serializable
data class Bookmark(
    val id: String,
    val videoPath: String,
    val timestamp: Long,
    val label: String,
    val createdAt: Instant,
)
