package com.tunnelwand.core.data.adapter

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.AuditLogRepository
import com.tunnelwand.core.model.AuditLogEntry
import com.tunnelwand.core.network.api.AuditLogApi
import com.tunnelwand.core.network.safeApiCall
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuditLogRepositoryAdapter @Inject constructor(
    private val api: AuditLogApi,
) : AuditLogRepository {

    override suspend fun listAuditLog(limit: Int?, offset: Int?): Result<List<AuditLogEntry>> {
        return safeApiCall {
            api.listAuditLog(limit, offset).map { dto ->
                AuditLogEntry(
                    id = dto.id,
                    eventType = dto.eventType,
                    action = dto.action,
                    severity = dto.severity,
                    detail = dto.detail,
                    ipAddress = dto.ipAddress,
                    deviceId = dto.deviceId,
                    deviceName = dto.deviceName,
                    createdAt = dto.createdAt,
                )
            }
        }
    }
}
