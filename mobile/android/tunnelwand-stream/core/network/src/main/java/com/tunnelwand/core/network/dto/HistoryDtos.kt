package com.tunnelwand.core.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class HistoryListResponse(
    @SerialName("entries")
    val entries: List<HistoryEntryDto>,
    @SerialName("total")
    val total: Int = 0,
)

/** `GET /api/v1/history/progress`: [entry] is null for a never-played video. */
@Serializable
data class VideoProgressResponse(
    @SerialName("entry")
    val entry: HistoryEntryDto? = null,
)
