package com.tunnelwand.core.model

import kotlinx.serialization.Serializable

@Serializable
data class FileEntry(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val size: Long = 0L,
    val modifiedAt: Long = 0L,
    val extension: String = "",
    val mimeType: String = "",
    val thumbnailUrl: String? = null,
    /** Duration in milliseconds, when known from the desktop's indexed media library. */
    val durationMs: Long? = null,
    /** Last playback position in milliseconds, from watch history. Null when never played. */
    val resumePositionMs: Long? = null,
    val isWatchCompleted: Boolean = false,
    /**
     * True when this entry came from the desktop's indexed media library
     * (`GET /api/v1/videos`) rather than a raw filesystem listing
     * (`GET /api/v1/browse`) — the former carries a trustworthy thumbnail/
     * duration, the latter never does.
     */
    val isIndexed: Boolean = false,
) {
    /** 0f..1f resume position, or null when there is nothing to resume. */
    val resumeProgress: Float?
        get() {
            val position = resumePositionMs ?: return null
            val duration = durationMs ?: return null
            if (duration <= 0L || isWatchCompleted) return null
            return (position.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
        }
}

/** A file that this app can actually do something with when tapped (play it). */
val FileEntry.isMedia: Boolean
    get() = isPlayableVideo || isPlayableAudio

val FileEntry.isPlayableVideo: Boolean
    get() {
        if (isDirectory) return false
        val ext = extension.trimStart('.').lowercase()
        if (ext in PLAYABLE_VIDEO_EXTENSIONS) return true
        // A known image extension must never be treated as a video, even if the
        // server reports a video/* mime type for it (some setups mislabel images).
        // The extension is the more reliable signal, so let it win over mime.
        if (ext in IMAGE_EXTENSIONS) return false
        return mimeType.normalizedMime().startsWith("video/")
    }

val FileEntry.isImage: Boolean
    get() {
        if (isDirectory) return false
        val ext = extension.trimStart('.').lowercase()
        if (ext in IMAGE_EXTENSIONS) return true
        if (ext in PLAYABLE_VIDEO_EXTENSIONS) return false
        return mimeType.normalizedMime().startsWith("image/")
    }

val FileEntry.isPlayableAudio: Boolean
    get() {
        if (isDirectory) return false
        val ext = extension.trimStart('.').lowercase()
        if (ext in PLAYABLE_AUDIO_EXTENSIONS) return true
        if (ext in PLAYABLE_VIDEO_EXTENSIONS || ext in IMAGE_EXTENSIONS) return false
        // Playlist files (e.g. .pls, .m3u) are text manifests, not decodable audio.
        // Some servers report an audio/* mime type for them (e.g. mime_guess maps
        // .pls -> "audio/scpls"), so the extension must win over the mime fallback.
        if (ext in NON_PLAYABLE_AUDIO_EXTENSIONS) return false
        return mimeType.normalizedMime().startsWith("audio/")
    }

private fun String.normalizedMime(): String = substringBefore(';').trim().lowercase()

val PLAYABLE_VIDEO_EXTENSIONS = setOf(
    "mp4",
    "mkv",
    "avi",
    "mov",
    "wmv",
    "flv",
    "webm",
    "m4v",
    "ts",
    "mts",
    "m2ts",
    "mpg",
    "mpeg",
    "3gp",
    "ogv",
)

val PLAYABLE_AUDIO_EXTENSIONS = setOf(
    "mp3",
    "flac",
    "wav",
    "aac",
    "ogg",
    "oga",
    "opus",
    "m4a",
    "wma",
    "aiff",
    "aif",
    "alac",
)

// Playlist manifest formats that must never be treated as playable audio, even
// though servers commonly report an audio/* mime type for them.
val NON_PLAYABLE_AUDIO_EXTENSIONS = setOf(
    "pls",
    "m3u",
    "m3u8",
)

val IMAGE_EXTENSIONS = setOf(
    "jpg",
    "jpeg",
    "png",
    "gif",
    "bmp",
    "webp",
    "tiff",
    "tif",
    "heic",
    "heif",
    "avif",
    "svg",
    "ico",
)
