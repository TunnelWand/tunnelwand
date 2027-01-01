package com.tunnelwand.core.model

/** How full the device is, and how much of that the app can give back. */
data class StorageUsage(
    val deviceTotalBytes: Long = 0L,
    val deviceUsedBytes: Long = 0L,
    val cacheBytes: Long = 0L,
    val downloadsBytes: Long = 0L,
)
