package com.tunnelwand.core.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class SyncPlaySessionDto(
    @SerialName("id")
    val id: String,
    @SerialName("name")
    val name: String = "",
    @SerialName("invite_code")
    val inviteCode: String = "",
    @SerialName("video_id")
    val videoId: String = "",
    @SerialName("video_path")
    val videoPath: String = "",
    @SerialName("video_name")
    val videoName: String = "",
    @SerialName("host_name")
    val hostName: String = "",
    @SerialName("participants")
    val participants: List<SyncPlayParticipantDto> = emptyList(),
    @SerialName("state")
    val state: String = "paused",
    @SerialName("position")
    val position: Long = 0L,
    /** When true only the host may play/pause/seek; everyone else follows. */
    @SerialName("host_only_control")
    val hostOnlyControl: Boolean = false,
    /**
     * Headcount cap including the host, or null when the session is uncapped.
     */
    @SerialName("max_participants")
    val maxParticipants: Int? = null,
    /** True when the room is at its cap and will refuse further joiners. */
    @SerialName("is_full")
    val isFull: Boolean = false,
    @SerialName("created_at")
    val createdAt: String = "",
)

@Serializable
data class SyncPlayParticipantDto(
    @SerialName("id")
    val id: String,
    @SerialName("name")
    val name: String = "",
    @SerialName("is_host")
    val isHost: Boolean = false,
    @SerialName("is_ready")
    val isReady: Boolean = false,
)

@Serializable
data class CreateSyncPlaySessionRequest(
    @SerialName("video_id")
    val videoId: String = "",
    @SerialName("video_path")
    val videoPath: String = "",
    @SerialName("name")
    val name: String = "Watch Together",
    /** When true only the host may play/pause/seek; everyone else follows. */
    @SerialName("host_only_control")
    val hostOnlyControl: Boolean = false,
    /**
     * Optional headcount cap including the host. Null (the default) creates an
     * uncapped session, so a host who does not know the count need not set it.
     */
    @SerialName("max_participants")
    val maxParticipants: Int? = null,
)

@Serializable
data class JoinSyncPlaySessionRequest(
    @SerialName("invite_code")
    val inviteCode: String,
)

@Serializable
data class LinkedDeviceDto(
    @SerialName("device_id")
    val deviceId: String,
    @SerialName("device_name")
    val deviceName: String = "",
    @SerialName("ip_address")
    val ipAddress: String? = null,
    @SerialName("last_seen_at")
    val lastSeenAt: String = "",
    @SerialName("is_online")
    val isOnline: Boolean = false,
    @SerialName("is_current_device")
    val isCurrentDevice: Boolean = false,
)

@Serializable
data class SyncPlayMessageDto(
    @SerialName("id")
    val id: String,
    @SerialName("sender_id")
    val senderId: String = "",
    @SerialName("sender_name")
    val senderName: String = "",
    @SerialName("text")
    val text: String = "",
    @SerialName("created_at")
    val createdAt: String = "",
)

@Serializable
data class SendSyncPlayMessageRequest(
    @SerialName("text")
    val text: String,
)

@Serializable
data class UpdateSyncPlayVideoRequest(
    @SerialName("video_path")
    val videoPath: String,
)

@Serializable
data class SetHostOnlyControlRequest(
    @SerialName("host_only_control")
    val hostOnlyControl: Boolean,
)
