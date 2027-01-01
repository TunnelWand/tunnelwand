package com.tunnelwand.feature.notifications

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.NotificationsRepository
import com.tunnelwand.core.model.NotificationEntry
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
class NotificationsViewModelTest {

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
    fun `init loads notifications and maps icon types`() = runTest {
        val sample = listOf(
            entry("1", "info", "Hi", "body"),
            entry("2", "download", "Done", "body"),
            entry("3", "share", "Shared", "body"),
            entry("4", "system", "Update", "body"),
        )
        val repo = FakeNotificationsRepository(listResult = Result.Success(sample))

        val vm = NotificationsViewModel(repo)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertEquals(4, state.notifications.size)
        assertEquals(NotificationType.INFO, state.notifications[0].type)
        assertEquals(NotificationType.DOWNLOAD, state.notifications[1].type)
        assertEquals(NotificationType.SHARE, state.notifications[2].type)
        assertEquals(NotificationType.SYSTEM, state.notifications[3].type)
    }

    @Test
    fun `init on error sets errorMessage`() = runTest {
        val repo = FakeNotificationsRepository(
            listResult = Result.Error(RuntimeException("x"), "offline"),
        )

        val vm = NotificationsViewModel(repo)
        advanceUntilIdle()

        assertEquals("offline", vm.uiState.value.errorMessage)
        assertTrue(vm.uiState.value.notifications.isEmpty())
    }

    @Test
    fun `markAllRead flips all isRead optimistically`() = runTest {
        val sample = listOf(entry("1", "info", "Hi", "x").copy(read = false))
        val repo = FakeNotificationsRepository(listResult = Result.Success(sample))

        val vm = NotificationsViewModel(repo)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.notifications.first().isRead)

        vm.markAllRead()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.notifications.all { it.isRead })
    }

    @Test
    fun `markAllRead error restores the unread state and sets errorMessage`() = runTest {
        val sample = listOf(entry("1", "info", "Hi", "x"))
        val repo = FakeNotificationsRepository(
            listResult = Result.Success(sample),
            markReadResult = Result.Error(RuntimeException("x"), "no network"),
        )

        val vm = NotificationsViewModel(repo)
        advanceUntilIdle()

        vm.markAllRead()
        advanceUntilIdle()

        assertEquals("no network", vm.uiState.value.errorMessage)
        assertTrue(vm.uiState.value.notifications.none { it.isRead })
    }

    @Test
    fun `clearAll empties list on success`() = runTest {
        val sample = listOf(entry("1", "info", "Hi", "x"))
        val repo = FakeNotificationsRepository(listResult = Result.Success(sample))

        val vm = NotificationsViewModel(repo)
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.notifications.size)

        vm.clearAll()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.notifications.isEmpty())
    }

    @Test
    fun `clearAll on error restores previous notifications and sets errorMessage`() = runTest {
        val sample = listOf(entry("1", "info", "Hi", "x"))
        val repo = FakeNotificationsRepository(
            listResult = Result.Success(sample),
            clearResult = Result.Error(RuntimeException("x"), "denied"),
        )

        val vm = NotificationsViewModel(repo)
        advanceUntilIdle()

        vm.clearAll()
        advanceUntilIdle()

        assertEquals(1, vm.uiState.value.notifications.size)
        assertEquals("denied", vm.uiState.value.errorMessage)
    }

    @Test
    fun `markReadLocally flips a single item only`() = runTest {
        val sample = listOf(
            entry("a", "info", "A", "x"),
            entry("b", "info", "B", "x"),
        )
        val repo = FakeNotificationsRepository(listResult = Result.Success(sample))

        val vm = NotificationsViewModel(repo)
        advanceUntilIdle()

        vm.markReadLocally("a")

        val items = vm.uiState.value.notifications
        assertTrue(items.first { it.id == "a" }.isRead)
        assertFalse(items.first { it.id == "b" }.isRead)
    }

    @Test
    fun `dismissError clears errorMessage`() = runTest {
        val repo = FakeNotificationsRepository(
            listResult = Result.Error(RuntimeException("x"), "fail"),
        )

        val vm = NotificationsViewModel(repo)
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.errorMessage)

        vm.dismissError()
        assertNull(vm.uiState.value.errorMessage)
    }

    private fun entry(id: String, icon: String, title: String, body: String): NotificationEntry =
        NotificationEntry(
            id = id,
            iconType = icon,
            title = title,
            body = body,
            read = false,
            createdAt = "2026-05-17T00:00:00Z",
        )
}

private class FakeNotificationsRepository(
    private val listResult: Result<List<NotificationEntry>> = Result.Success(emptyList()),
    private val markReadResult: Result<Boolean> = Result.Success(true),
    private val clearResult: Result<Boolean> = Result.Success(true),
) : NotificationsRepository {
    override suspend fun listNotifications(): Result<List<NotificationEntry>> = listResult
    override suspend fun markAllRead(): Result<Boolean> = markReadResult
    override suspend fun clearAll(): Result<Boolean> = clearResult
}
