package com.tunnelwand.core.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.ui.graphics.vector.ImageVector
import com.tunnelwand.core.model.PLAYABLE_VIDEO_EXTENSIONS

/**
 * Returns an appropriate Material icon for the given file extension.
 */
fun fileIconForExtension(extension: String): ImageVector {
    return when (extension.lowercase()) {
        // Video
        in PLAYABLE_VIDEO_EXTENSIONS -> Icons.Filled.VideoFile

        // Audio
        "mp3", "flac", "aac", "ogg", "wav", "wma", "m4a", "opus" -> Icons.Filled.AudioFile

        // Images
        "jpg", "jpeg", "png", "gif", "bmp", "webp", "svg", "heic", "heif" -> Icons.Filled.Image

        // Documents
        "pdf" -> Icons.Filled.PictureAsPdf
        "txt", "doc", "docx", "rtf", "odt" -> Icons.Filled.Description

        // Folder (used when isDirectory is true)
        "folder" -> Icons.Filled.Folder

        // Default
        else -> Icons.Filled.InsertDriveFile
    }
}
