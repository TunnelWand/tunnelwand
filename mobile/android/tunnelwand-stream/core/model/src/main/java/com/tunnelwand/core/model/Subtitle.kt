package com.tunnelwand.core.model

import kotlinx.serialization.Serializable

@Serializable
data class Subtitle(
    val index: Int,
    val language: String,
    val label: String,
    val isDefault: Boolean = false,
    val isForced: Boolean = false,
)
