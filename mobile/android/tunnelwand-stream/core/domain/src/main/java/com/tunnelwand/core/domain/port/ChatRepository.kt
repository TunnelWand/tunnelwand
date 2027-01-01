package com.tunnelwand.core.domain.port

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.model.ChatDevice
import com.tunnelwand.core.model.ChatMessage

interface ChatRepository {

    suspend fun listDevices(): Result<List<ChatDevice>>

    suspend fun getMessages(deviceId: String, limit: Int? = null): Result<List<ChatMessage>>

    suspend fun sendMessage(
        deviceId: String,
        deviceName: String,
        content: String,
    ): Result<ChatMessage>
}
