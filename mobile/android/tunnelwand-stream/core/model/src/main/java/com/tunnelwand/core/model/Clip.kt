package com.tunnelwand.core.model

data class Clip(
    val id: Long,
    val videoId: Long,
    val videoName: String,
    val title: String,
    val startSecs: Double,
    val endSecs: Double,
    val durationSecs: Double,
    val outputPath: String? = null,
    val status: String,
    val createdAt: String,
)

data class CropRect(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
)
