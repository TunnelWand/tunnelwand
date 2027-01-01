package com.tunnelwand.core.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class AuditLogEntryDto(
    val id: Long,
    @SerialName("event_type") val eventType: String,
    val action: String,
    val severity: String,
    val detail: String? = null,
    @SerialName("ip_address") val ipAddress: String? = null,
    @SerialName("device_id") val deviceId: String? = null,
    @SerialName("device_name") val deviceName: String? = null,
    @SerialName("created_at") val createdAt: String,
)
