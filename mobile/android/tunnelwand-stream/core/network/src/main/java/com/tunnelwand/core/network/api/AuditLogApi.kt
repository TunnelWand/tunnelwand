package com.tunnelwand.core.network.api

import com.tunnelwand.core.network.dto.AuditLogEntryDto
import retrofit2.http.GET
import retrofit2.http.Query

interface AuditLogApi {

    @GET("api/v1/auditlog")
    suspend fun listAuditLog(
        @Query("limit") limit: Int? = null,
        @Query("offset") offset: Int? = null,
    ): List<AuditLogEntryDto>
}
