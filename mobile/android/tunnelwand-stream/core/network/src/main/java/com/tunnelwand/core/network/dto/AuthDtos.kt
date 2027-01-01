package com.tunnelwand.core.network.dto

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class PairRequest(
    @SerialName("pairing_code")
    val pairingCode: String,
    @SerialName("device_id")
    val deviceId: String? = null,
    @SerialName("device_secret")
    val deviceSecret: String? = null,
    @SerialName("device_name")
    val deviceName: String? = null,
    @SerialName("manufacturer")
    val manufacturer: String? = null,
    @SerialName("model")
    val model: String? = null,
    @SerialName("android_version")
    val androidVersion: String? = null,
    @SerialName("sdk_int")
    val sdkInt: Int? = null,
)

@Serializable
data class PairResponse(
    @SerialName("device_id")
    val deviceId: String? = null,
    @SerialName("token")
    val token: String,
    @SerialName("expires_in")
    val expiresIn: Long,
    @SerialName("refresh_token")
    val refreshToken: String? = null,
)

@Serializable
data class RefreshTokenRequest(
    @SerialName("refresh_token")
    val refreshToken: String,
)

@Serializable
data class RefreshTokenResponse(
    @SerialName("token")
    val token: String,
    @SerialName("refresh_token")
    val refreshToken: String,
    @SerialName("expires_in")
    val expiresIn: Long,
)

@Serializable
data class ApiResponse<T>(
    @SerialName("status")
    val status: String,
    @SerialName("message")
    val message: String,
    @SerialName("timestamp")
    val timestamp: String? = null,
    @SerialName("data")
    val data: T? = null,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class LoginRequest(
    @SerialName("email")
    val email: String,
    @SerialName("password")
    val password: String,
    // Sent although it is the default: without it the server records a
    // desktop session.
    @EncodeDefault
    @SerialName("platform")
    val platform: String = "android",
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class SignupRequest(
    @SerialName("email")
    val email: String,
    @SerialName("username")
    val username: String,
    @SerialName("password")
    val password: String,
    // Sent although it is the default: without it the server records a
    // desktop session.
    @EncodeDefault
    @SerialName("platform")
    val platform: String = "android",
)

@Serializable
data class ForgotPasswordRequest(
    @SerialName("email")
    val email: String,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class GoogleNonceRequest(
    // Decides which Google client the server answers with.
    @EncodeDefault
    @SerialName("platform")
    val platform: String = "android",
)

@Serializable
data class GoogleChallengeData(
    @SerialName("nonce")
    val nonce: String,
    @SerialName("client_id")
    val clientId: String,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class GoogleAuthRequest(
    @SerialName("id_token")
    val idToken: String,
    @SerialName("nonce")
    val nonce: String,
    @EncodeDefault
    @SerialName("platform")
    val platform: String = "android",
)

@Serializable
data class AccountAuthData(
    @SerialName("token")
    val token: String,
    @SerialName("refresh_token")
    val refreshToken: String? = null,
    @SerialName("user")
    val user: AccountUserDto? = null,
    // Set when a Google sign-in changed an account that already had the address.
    @SerialName("notice")
    val notice: String? = null,
)

@Serializable
data class AccountUserDto(
    @SerialName("id")
    val id: String? = null,
    @SerialName("user_id")
    val userId: String? = null,
    @SerialName("email")
    val email: String? = null,
    @SerialName("username")
    val username: String? = null,
)

@Serializable
data class RenameDeviceRequest(
    @SerialName("device_name")
    val deviceName: String,
)

@Serializable
data class RenameDeviceResponse(
    @SerialName("success")
    val success: Boolean = false,
    @SerialName("device_name")
    val deviceName: String = "",
)
