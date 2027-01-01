package com.tunnelwand.core.domain.port

import com.tunnelwand.core.model.StorageUsage

/** The app's own files on this device. */
interface DeviceStorage {

    suspend fun usage(): StorageUsage

    /** Empties the caches. False when something could not be deleted. */
    suspend fun clearCache(): Boolean
}
