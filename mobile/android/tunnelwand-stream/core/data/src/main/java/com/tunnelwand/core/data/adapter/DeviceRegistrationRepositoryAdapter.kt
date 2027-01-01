package com.tunnelwand.core.data.adapter

import com.tunnelwand.core.common.DispatcherProvider
import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.DeviceRegistrationRepository
import com.tunnelwand.core.network.TokenRefresher
import com.tunnelwand.core.network.api.AuthApi
import com.tunnelwand.core.network.dto.RenameDeviceRequest
import com.tunnelwand.core.network.safeApiCall
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DeviceRegistrationRepositoryAdapter @Inject constructor(
    private val authApi: AuthApi,
    private val tokenRefresher: TokenRefresher,
    private val dispatcherProvider: DispatcherProvider,
) : DeviceRegistrationRepository {

    override suspend fun renameThisDevice(name: String): Result<Unit> =
        safeApiCall {
            authApi.renameDevice(RenameDeviceRequest(name))
            Unit
        }

    override suspend fun refreshAccessToken() {
        // TokenRefresher blocks: it is also called from OkHttp's thread.
        withContext(dispatcherProvider.io) { tokenRefresher.refreshAccessToken() }
    }
}
