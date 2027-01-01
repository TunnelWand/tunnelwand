package com.tunnelwand.feature.auditlog

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.AuditLogRepository
import com.tunnelwand.core.model.AuditLogEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuditLogViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `init triggers refresh and populates entries on success`() = runTest {
        val sample = listOf(entry(1, "auth", "device_paired"))
        val repo = FakeAuditLogRepository(listResult = Result.Success(sample))

        val vm = AuditLogViewModel(repo)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertEquals(sample, state.entries)
        assertNull(state.errorMessage)
    }

    @Test
    fun `refresh on error sets errorMessage`() = runTest {
        val repo = FakeAuditLogRepository(
            listResult = Result.Error(RuntimeException("boom"), "network down"),
        )

        val vm = AuditLogViewModel(repo)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertTrue(state.entries.isEmpty())
        assertEquals("network down", state.errorMessage)
    }

    @Test
    fun `dismissError clears the errorMessage`() = runTest {
        val repo = FakeAuditLogRepository(
            listResult = Result.Error(RuntimeException("x"), "fail"),
        )

        val vm = AuditLogViewModel(repo)
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.errorMessage)

        vm.dismissError()
        assertNull(vm.uiState.value.errorMessage)
    }

    private fun entry(id: Long, eventType: String, action: String): AuditLogEntry =
        AuditLogEntry(
            id = id,
            eventType = eventType,
            action = action,
            severity = "info",
            createdAt = "2026-05-17T00:00:00Z",
        )
}

private class FakeAuditLogRepository(
    private val listResult: Result<List<AuditLogEntry>> = Result.Success(emptyList()),
) : AuditLogRepository {
    override suspend fun listAuditLog(limit: Int?, offset: Int?): Result<List<AuditLogEntry>> =
        listResult
}
