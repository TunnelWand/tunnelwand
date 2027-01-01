package com.tunnelwand.core.common

import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Formats a file size in bytes to a human-readable string.
 * Example: 1536 -> "1.5 KB", 1048576 -> "1.0 MB"
 */
fun Long.formatFileSize(): String {
    if (this <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    val digitGroups = (Math.log10(this.toDouble()) / Math.log10(1024.0)).toInt()
    val index = digitGroups.coerceAtMost(units.lastIndex)
    return String.format(
        Locale.US,
        "%.1f %s",
        this / Math.pow(1024.0, index.toDouble()),
        units[index],
    )
}

/**
 * Formats a duration in milliseconds to HH:MM:SS or MM:SS.
 * Example: 3661000 -> "1:01:01", 65000 -> "1:05"
 */
fun Long.formatDuration(): String {
    if (this <= 0) return "0:00"
    val hours = TimeUnit.MILLISECONDS.toHours(this)
    val minutes = TimeUnit.MILLISECONDS.toMinutes(this) % 60
    val seconds = TimeUnit.MILLISECONDS.toSeconds(this) % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}

/**
 * Formats a duration in seconds to HH:MM:SS or MM:SS.
 */
fun Long.formatDurationSeconds(): String = (this * 1000L).formatDuration()

/**
 * Formats a Unix timestamp in milliseconds to a human-readable date/time string.
 * Example: 1700000000000 -> "Nov 14, 2023 10:13 PM"
 */
fun Long.formatTimestamp(): String {
    if (this <= 0) return ""
    val sdf = java.text.SimpleDateFormat("MMM dd, yyyy hh:mm a", Locale.getDefault())
    return sdf.format(java.util.Date(this))
}

/**
 * Formats a Unix timestamp in seconds to a relative time string.
 * Example: "2 hours ago", "Just now", "3 days ago"
 */
fun Long.formatRelativeTime(): String {
    val now = System.currentTimeMillis()
    val diffMs = now - (this * 1000L)
    val seconds = diffMs / 1000
    val minutes = seconds / 60
    val hours = minutes / 60
    val days = hours / 24

    return when {
        seconds < 60 -> "Just now"
        minutes < 60 -> "${minutes}m ago"
        hours < 24 -> "${hours}h ago"
        days < 7 -> "${days}d ago"
        days < 30 -> "${days / 7}w ago"
        days < 365 -> "${days / 30}mo ago"
        else -> "${days / 365}y ago"
    }
}
