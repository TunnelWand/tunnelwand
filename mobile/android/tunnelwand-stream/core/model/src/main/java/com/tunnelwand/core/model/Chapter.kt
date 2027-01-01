package com.tunnelwand.core.model

import kotlinx.serialization.Serializable

@Serializable
data class Chapter(
    val title: String,
    val startTime: Long,
    val endTime: Long,
    val thumbnailUrl: String? = null,
)
