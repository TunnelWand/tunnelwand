package com.tunnelwand.core.domain.port

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.model.AuditLogEntry

interface AuditLogRepository {

    suspend fun listAuditLog(limit: Int? = null, offset: Int? = null): Result<List<AuditLogEntry>>

}
