package com.tunnelwand.core.network.api

import com.tunnelwand.core.network.dto.PairRequest
import com.tunnelwand.core.network.dto.RenameDeviceRequest
import com.tunnelwand.core.network.dto.RenameDeviceResponse
import com.tunnelwand.core.network.dto.PairResponse
import retrofit2.http.Body
import retrofit2.http.POST

interface AuthApi {

    /**
     * Rename THIS device server-side. The name is baked into the auth token at
     * pair time, so renaming locally alone would leave other devices seeing the
     * old name until re-pairing.
     */
    @POST("api/v1/auth/device-name")
    suspend fun renameDevice(@Body request: RenameDeviceRequest): RenameDeviceResponse

    @POST("api/v1/auth/pair")
    suspend fun pair(@Body request: PairRequest): PairResponse
}
