package com.tunnelwand.core.domain.port

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.model.Clip
import com.tunnelwand.core.model.CropRect

interface ClipsRepository {

    suspend fun listClips(): Result<List<Clip>>

    suspend fun createClip(
        videoId: Long,
        title: String,
        startSecs: Double,
        endSecs: Double,
        crop: CropRect? = null,
        videoPath: String? = null,
    ): Result<Clip>

    suspend fun deleteClip(id: Long): Result<Boolean>

    suspend fun getClipStreamUrl(id: Long): Result<String>
}
