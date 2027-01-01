package com.tunnelwand.core.domain.port

import com.tunnelwand.core.common.Result

/** How the paired desktop knows this device. */
interface DeviceRegistrationRepository {

    suspend fun renameThisDevice(name: String): Result<Unit>

    /** Mints a new access token; the device name is carried in its claims. */
    suspend fun refreshAccessToken()
}
