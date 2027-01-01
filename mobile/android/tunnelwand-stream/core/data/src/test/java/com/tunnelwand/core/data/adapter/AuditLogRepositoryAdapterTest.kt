package com.tunnelwand.core.data.adapter

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.network.api.AuditLogApi
import com.tunnelwand.core.network.dto.AuditLogEntryDto
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuditLogRepositoryAdapterTest {

    @Test
    fun `listAuditLog maps Dto fields to domain`() = runTest {
        val api = object : AuditLogApi {
            override suspend fun listAuditLog(limit: Int?, offset: Int?): List<AuditLogEntryDto> {
                assertEquals(50, limit)
                assertEquals(10, offset)
                return listOf(
                    AuditLogEntryDto(
                        id = 7,
                        eventType = "auth",
                        action = "paired",
                        severity = "info",
                        detail = "phone",
                        ipAddress = "127.0.0.1",
                        deviceId = "dev-1",
                        deviceName = "Phone",
                        createdAt = "2026-05-17T00:00:00Z",
                    ),
                )
            }
        }
        val repo = AuditLogRepositoryAdapter(api)

        val result = repo.listAuditLog(limit = 50, offset = 10)
        assertTrue(result is Result.Success)
        val entry = (result as Result.Success).data.first()
        assertEquals(7L, entry.id)
        assertEquals("auth", entry.eventType)
        assertEquals("paired", entry.action)
        assertEquals("info", entry.severity)
        assertEquals("phone", entry.detail)
        assertEquals("dev-1", entry.deviceId)
        assertEquals("Phone", entry.deviceName)
    }

    @Test
    fun `listAuditLog propagates network errors as Result_Error`() = runTest {
        val api = object : AuditLogApi {
            override suspend fun listAuditLog(limit: Int?, offset: Int?): List<AuditLogEntryDto> {
                throw java.io.IOException("offline")
            }
        }
        val repo = AuditLogRepositoryAdapter(api)
        val result = repo.listAuditLog()
        assertTrue(result is Result.Error)
    }
}
