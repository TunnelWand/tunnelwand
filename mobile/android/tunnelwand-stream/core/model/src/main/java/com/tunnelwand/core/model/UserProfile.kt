package com.tunnelwand.core.model

import kotlinx.serialization.Serializable

@Serializable
data class UserProfile(
    val id: String,
    val username: String,
    val email: String = "",
    val avatarUrl: String? = null,
)
