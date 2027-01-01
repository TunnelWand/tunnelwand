package com.tunnelwand.core.data.adapter

import android.content.Context
import android.os.Environment
import android.os.StatFs
import com.tunnelwand.core.common.DispatcherProvider
import com.tunnelwand.core.data.download.downloadsDirectory
import com.tunnelwand.core.domain.port.DeviceStorage
import com.tunnelwand.core.model.StorageUsage
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.withContext

@Singleton
class DeviceStorageAdapter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
) : DeviceStorage {

    override suspend fun usage(): StorageUsage = withContext(dispatchers.io) {
        val volume = StatFs(Environment.getDataDirectory().path)
        val total = volume.blockCountLong * volume.blockSizeLong
        val free = volume.availableBlocksLong * volume.blockSizeLong
        StorageUsage(
            deviceTotalBytes = total,
            deviceUsedBytes = (total - free).coerceAtLeast(0L),
            cacheBytes = cacheDirectories().sumOf(::sizeOf),
            downloadsBytes = sizeOf(downloadsDirectory(context)),
        )
    }

    override suspend fun clearCache(): Boolean = withContext(dispatchers.io) {
        cacheDirectories().map(::clearContents).all { it }
    }

    private fun cacheDirectories() = listOfNotNull(context.cacheDir, context.externalCacheDir)
}
