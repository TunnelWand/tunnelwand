package com.tunnelwand.core.data.adapter

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.WatchRoomRepository
import com.tunnelwand.core.model.PairedDevice
import com.tunnelwand.core.model.WatchRoom
import com.tunnelwand.core.model.WatchRoomMessage
import com.tunnelwand.core.model.WatchRoomParticipant
import com.tunnelwand.core.network.api.SyncPlayApi
import com.tunnelwand.core.network.dto.CreateSyncPlaySessionRequest
import com.tunnelwand.core.network.dto.JoinSyncPlaySessionRequest
import com.tunnelwand.core.network.dto.LinkedDeviceDto
import com.tunnelwand.core.network.dto.SendSyncPlayMessageRequest
import com.tunnelwand.core.network.dto.SetHostOnlyControlRequest
import com.tunnelwand.core.network.dto.SyncPlayMessageDto
import com.tunnelwand.core.network.dto.SyncPlaySessionDto
import com.tunnelwand.core.network.dto.UpdateSyncPlayVideoRequest
import com.tunnelwand.core.network.safeApiCall
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WatchRoomRepositoryAdapter @Inject constructor(
    private val api: SyncPlayApi,
) : WatchRoomRepository {

    override suspend fun listRooms(): Result<List<WatchRoom>> =
        safeApiCall { api.listSessions().map { it.toDomain() } }

    override suspend fun listPairedDevices(): Result<List<PairedDevice>> =
        safeApiCall { api.listLinkedDevices().map { it.toDomain() } }

    override suspend fun createRoom(
        videoPath: String,
        name: String,
        hostOnlyControl: Boolean,
    ): Result<WatchRoom> = safeApiCall {
        api.createSession(
            CreateSyncPlaySessionRequest(
                videoPath = videoPath,
                name = name,
                hostOnlyControl = hostOnlyControl,
            ),
        ).toDomain()
    }

    override suspend fun joinRoom(inviteCode: String): Result<WatchRoom> =
        safeApiCall { api.joinSession(JoinSyncPlaySessionRequest(inviteCode)).toDomain() }

    override suspend fun getRoom(id: String): Result<WatchRoom> =
        safeApiCall { api.getSession(id).toDomain() }

    override suspend fun setRoomVideo(id: String, videoPath: String): Result<WatchRoom> =
        safeApiCall {
            api.updateSessionVideo(id, UpdateSyncPlayVideoRequest(videoPath = videoPath)).toDomain()
        }

    override suspend fun setHostOnlyControl(id: String, enabled: Boolean): Result<WatchRoom> =
        safeApiCall {
            api.setHostOnlyControl(id, SetHostOnlyControlRequest(enabled)).toDomain()
        }

    override suspend fun leaveRoom(id: String): Result<Unit> =
        safeApiCall {
            api.leaveSession(id)
            Unit
        }

    override suspend fun listMessages(id: String): Result<List<WatchRoomMessage>> =
        safeApiCall { api.listMessages(id).map { it.toDomain() } }

    override suspend fun sendMessage(id: String, text: String): Result<WatchRoomMessage> =
        safeApiCall { api.sendMessage(id, SendSyncPlayMessageRequest(text)).toDomain() }

    private fun SyncPlaySessionDto.toDomain() = WatchRoom(
        id = id,
        name = name,
        inviteCode = inviteCode,
        videoPath = videoPath,
        videoName = videoName,
        hostName = hostName,
        participants = participants.map { WatchRoomParticipant(it.id, it.name, it.isHost) },
        state = state,
        hostOnlyControl = hostOnlyControl,
        maxParticipants = maxParticipants,
        isFull = isFull,
    )

    private fun SyncPlayMessageDto.toDomain() = WatchRoomMessage(
        id = id,
        senderId = senderId,
        senderName = senderName,
        text = text,
        createdAt = createdAt,
    )

    private fun LinkedDeviceDto.toDomain() = PairedDevice(
        id = deviceId,
        name = deviceName,
        ipAddress = ipAddress,
        isOnline = isOnline,
        isCurrentDevice = isCurrentDevice,
    )
}
