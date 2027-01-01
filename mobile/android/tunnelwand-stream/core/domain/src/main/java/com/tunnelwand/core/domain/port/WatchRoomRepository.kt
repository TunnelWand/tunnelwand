package com.tunnelwand.core.domain.port

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.model.PairedDevice
import com.tunnelwand.core.model.WatchRoom
import com.tunnelwand.core.model.WatchRoomMessage

/** Watch Together sessions hosted by the desktop. */
interface WatchRoomRepository {

    suspend fun listRooms(): Result<List<WatchRoom>>

    suspend fun listPairedDevices(): Result<List<PairedDevice>>

    suspend fun createRoom(
        videoPath: String = "",
        name: String = "Watch Together",
        hostOnlyControl: Boolean = false,
    ): Result<WatchRoom>

    suspend fun joinRoom(inviteCode: String): Result<WatchRoom>

    suspend fun getRoom(id: String): Result<WatchRoom>

    suspend fun setRoomVideo(id: String, videoPath: String): Result<WatchRoom>

    suspend fun setHostOnlyControl(id: String, enabled: Boolean): Result<WatchRoom>

    suspend fun leaveRoom(id: String): Result<Unit>

    suspend fun listMessages(id: String): Result<List<WatchRoomMessage>>

    suspend fun sendMessage(id: String, text: String): Result<WatchRoomMessage>
}
