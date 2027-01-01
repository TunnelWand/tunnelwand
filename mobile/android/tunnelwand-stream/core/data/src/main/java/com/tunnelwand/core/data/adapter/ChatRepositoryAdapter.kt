package com.tunnelwand.core.data.adapter

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.ChatRepository
import com.tunnelwand.core.model.ChatDevice
import com.tunnelwand.core.model.ChatMessage
import com.tunnelwand.core.network.api.ChatApi
import com.tunnelwand.core.network.dto.ChatDeviceDto
import com.tunnelwand.core.network.dto.ChatMessageDto
import com.tunnelwand.core.network.dto.SendChatMessageRequest
import com.tunnelwand.core.network.safeApiCall
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ChatRepositoryAdapter @Inject constructor(
    private val api: ChatApi,
) : ChatRepository {

    override suspend fun listDevices(): Result<List<ChatDevice>> {
        return safeApiCall { api.listDevices().map(::toDevice) }
    }

    override suspend fun getMessages(deviceId: String, limit: Int?): Result<List<ChatMessage>> {
        return safeApiCall { api.getMessages(deviceId, limit).map(::toMessage) }
    }

    override suspend fun sendMessage(
        deviceId: String,
        deviceName: String,
        content: String,
    ): Result<ChatMessage> {
        return safeApiCall {
            toMessage(
                api.sendMessage(
                    SendChatMessageRequest(deviceId, deviceName, content),
                ),
            )
        }
    }

    private fun toDevice(d: ChatDeviceDto): ChatDevice = ChatDevice(
        deviceId = d.deviceId,
        deviceName = d.deviceName,
        lastMessage = d.lastMessage,
        unreadCount = d.unreadCount,
        isOnline = d.isOnline,
    )

    private fun toMessage(m: ChatMessageDto): ChatMessage = ChatMessage(
        id = m.id,
        deviceId = m.deviceId,
        deviceName = m.deviceName,
        direction = m.direction,
        content = m.content,
        fileName = m.fileName,
        fileSize = m.fileSize,
        createdAt = m.createdAt,
    )
}
