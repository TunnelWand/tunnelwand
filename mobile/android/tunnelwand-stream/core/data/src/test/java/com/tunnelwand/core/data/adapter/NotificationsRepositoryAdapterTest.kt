package com.tunnelwand.core.data.adapter

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.network.api.NotificationsApi
import com.tunnelwand.core.network.dto.NotificationDto
import com.tunnelwand.core.network.dto.NotificationsAckResponse
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationsRepositoryAdapterTest {

    private fun api(
        list: List<NotificationDto> = emptyList(),
        markRead: NotificationsAckResponse = NotificationsAckResponse(markedRead = true),
        clear: NotificationsAckResponse = NotificationsAckResponse(cleared = true),
        throwOnList: Throwable? = null,
    ) = object : NotificationsApi {
        override suspend fun listNotifications(): List<NotificationDto> {
            throwOnList?.let { throw it }
            return list
        }
        override suspend fun markAllRead() = markRead
        override suspend fun clearAll() = clear
    }

    @Test
    fun `listNotifications maps Dto fields`() = runTest {
        val dto = NotificationDto(
            id = "n1",
            iconType = "share",
            title = "Alice shared a clip",
            body = "Inception (intro).mp4",
            read = false,
            createdAt = "2026-05-17T00:00:00Z",
        )
        val repo = NotificationsRepositoryAdapter(api(list = listOf(dto)))
        val result = repo.listNotifications()
        assertTrue(result is Result.Success)
        val e = (result as Result.Success).data.first()
        assertEquals("n1", e.id)
        assertEquals("share", e.iconType)
        assertEquals("Alice shared a clip", e.title)
        assertEquals(false, e.read)
    }

    @Test
    fun `markAllRead returns true when response empty`() = runTest {
        val repo = NotificationsRepositoryAdapter(api(markRead = NotificationsAckResponse()))
        val result = repo.markAllRead()
        assertTrue(result is Result.Success)
        assertEquals(true, (result as Result.Success).data)
    }

    @Test
    fun `clearAll returns Success`() = runTest {
        val repo = NotificationsRepositoryAdapter(api())
        val result = repo.clearAll()
        assertTrue(result is Result.Success)
    }

    @Test
    fun `network error becomes Result_Error`() = runTest {
        val repo = NotificationsRepositoryAdapter(api(throwOnList = java.io.IOException("x")))
        val result = repo.listNotifications()
        assertTrue(result is Result.Error)
    }
}
