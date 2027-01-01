package com.tunnelwand.core.model

/** A Watch Together session as the desktop describes it. */
data class WatchRoom(
    val id: String,
    val name: String,
    /** Blank unless this device has joined: only participants are told the code. */
    val inviteCode: String,
    val videoPath: String,
    val videoName: String,
    val hostName: String,
    val participants: List<WatchRoomParticipant>,
    val state: String,
    /** When true only the host may play/pause/seek. */
    val hostOnlyControl: Boolean,
    /** Headcount cap including the host, or null when uncapped. */
    val maxParticipants: Int?,
    val isFull: Boolean,
)

data class WatchRoomParticipant(
    val id: String,
    val name: String,
    val isHost: Boolean,
)

data class WatchRoomMessage(
    val id: String,
    val senderId: String,
    val senderName: String,
    val text: String,
    val createdAt: String,
)

data class PairedDevice(
    val id: String,
    val name: String,
    val ipAddress: String?,
    val isOnline: Boolean,
    val isCurrentDevice: Boolean,
)
