package com.tunnelwand.core.network.api

import com.tunnelwand.core.network.dto.AccountAuthData
import com.tunnelwand.core.network.dto.ApiResponse
import com.tunnelwand.core.network.dto.ForgotPasswordRequest
import com.tunnelwand.core.network.dto.GoogleAuthRequest
import com.tunnelwand.core.network.dto.GoogleChallengeData
import com.tunnelwand.core.network.dto.GoogleNonceRequest
import com.tunnelwand.core.network.dto.LoginRequest
import com.tunnelwand.core.network.dto.SignupRequest
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Url

/**
 * The TunnelWand account backend, which is not the paired desktop: it must be
 * built on a client that neither sends the pairing token nor pins the desktop's
 * certificate.
 */
interface AccountApi {

    @POST
    suspend fun login(
        @Url url: String,
        @Body request: LoginRequest,
    ): ApiResponse<AccountAuthData>

    @POST
    suspend fun signup(
        @Url url: String,
        @Body request: SignupRequest,
    ): ApiResponse<AccountAuthData>

    /** The Google client and single-use nonce to sign in with. */
    @POST
    suspend fun googleNonce(
        @Url url: String,
        @Body request: GoogleNonceRequest,
    ): ApiResponse<GoogleChallengeData>

    @POST
    suspend fun googleSignIn(
        @Url url: String,
        @Body request: GoogleAuthRequest,
    ): ApiResponse<AccountAuthData>

    /** Answers the same whether or not an account has the address. */
    @POST
    suspend fun forgotPassword(
        @Url url: String,
        @Body request: ForgotPasswordRequest,
    ): ApiResponse<Unit>
}
