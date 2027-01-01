package com.tunnelwand.feature.player

/**
 * Tracks which media item this player screen put into the shared service
 * player, and whether that player's position means anything yet. The service
 * outlives the screen, so it can still hold the previous video, and a player
 * that has not finished preparing reports 0.
 */
internal class LoadedMedia {
    private var mediaId: String? = null
    private var isReady = false

    /** True once any load has become ready, so a reload keeps its position. */
    var hasPlayed = false
        private set

    fun load(id: String) {
        mediaId = id
        isReady = false
    }

    fun owns(id: String?): Boolean = id != null && id == mediaId

    fun markReady(id: String?) {
        if (!owns(id)) return
        isReady = true
        hasPlayed = true
    }

    fun canSaveProgress(id: String?): Boolean = isReady && owns(id)
}
