package com.tunnelwand.core.model

data class AuditLogEntry(
    val id: Long,
    val eventType: String,
    val action: String,
    val severity: String,
    val detail: String? = null,
    val ipAddress: String? = null,
    val deviceId: String? = null,
    val deviceName: String? = null,
    val createdAt: String,
)
