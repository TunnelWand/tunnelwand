package com.tunnelwand.core.data.adapter

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.network.api.ChatApi
import com.tunnelwand.core.network.dto.ChatDeviceDto
import com.tunnelwand.core.network.dto.ChatMessageDto
import com.tunnelwand.core.network.dto.SendChatMessageRequest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatRepositoryAdapterTest {

    private fun sampleDevice() = ChatDeviceDto(
        deviceId = "dev-1",
        deviceName = "Phone",
        lastMessage = "hello",
        unreadCount = 2,
        isOnline = true,
    )

    private fun sampleMessage() = ChatMessageDto(
        id = 1,
        deviceId = "dev-1",
        deviceName = "Phone",
        direction = "outbound",
        content = "hi",
        createdAt = "2026-05-17T00:00:00Z",
    )

    @Test
    fun `listDevices maps Dto fields`() = runTest {
        val api = object : ChatApi {
            override suspend fun listDevices(): List<ChatDeviceDto> = listOf(sampleDevice())
            override suspend fun getMessages(deviceId: String, limit: Int?): List<ChatMessageDto> =
                emptyList()
            override suspend fun sendMessage(request: SendChatMessageRequest): ChatMessageDto =
                sampleMessage()
        }
        val repo = ChatRepositoryAdapter(api)
        val result = repo.listDevices()
        assertTrue(result is Result.Success)
        val d = (result as Result.Success).data.first()
        assertEquals("dev-1", d.deviceId)
        assertEquals("Phone", d.deviceName)
        assertEquals(2L, d.unreadCount)
        assertEquals(true, d.isOnline)
        assertEquals("hello", d.lastMessage)
    }

    @Test
    fun `getMessages forwards deviceId and limit`() = runTest {
        var receivedId = ""
        var receivedLimit: Int? = null
        val api = object : ChatApi {
            override suspend fun listDevices(): List<ChatDeviceDto> = emptyList()
            override suspend fun getMessages(deviceId: String, limit: Int?): List<ChatMessageDto> {
                receivedId = deviceId
                receivedLimit = limit
                return listOf(sampleMessage())
            }
            override suspend fun sendMessage(request: SendChatMessageRequest) = sampleMessage()
        }
        val repo = ChatRepositoryAdapter(api)
        repo.getMessages(deviceId = "dev-2", limit = 25)
        assertEquals("dev-2", receivedId)
        assertEquals(25, receivedLimit)
    }

    @Test
    fun `sendMessage builds request and maps response`() = runTest {
        var capturedReq: SendChatMessageRequest? = null
        val api = object : ChatApi {
            override suspend fun listDevices(): List<ChatDeviceDto> = emptyList()
            override suspend fun getMessages(deviceId: String, limit: Int?): List<ChatMessageDto> =
                emptyList()
            override suspend fun sendMessage(request: SendChatMessageRequest): ChatMessageDto {
                capturedReq = request
                return sampleMessage()
            }
        }
        val repo = ChatRepositoryAdapter(api)
        val result = repo.sendMessage("dev-1", "Phone", "hi")
        assertTrue(result is Result.Success)
        assertNotNull(capturedReq)
        assertEquals("dev-1", capturedReq!!.deviceId)
        assertEquals("Phone", capturedReq!!.deviceName)
        assertEquals("hi", capturedReq!!.content)
        val msg = (result as Result.Success).data
        assertEquals(1L, msg.id)
        assertEquals("outbound", msg.direction)
    }
}
