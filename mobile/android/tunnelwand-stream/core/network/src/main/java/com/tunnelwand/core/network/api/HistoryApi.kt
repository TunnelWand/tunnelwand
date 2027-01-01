package com.tunnelwand.core.network.api

import com.tunnelwand.core.network.dto.HistoryEntryDto
import com.tunnelwand.core.network.dto.HistoryListResponse
import com.tunnelwand.core.network.dto.PlaybackProgressRequest
import com.tunnelwand.core.network.dto.VideoProgressResponse
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface HistoryApi {

    @GET("api/v1/history")
    suspend fun listHistory(): HistoryListResponse

    @GET("api/v1/history/recent")
    suspend fun getRecentHistory(): List<HistoryEntryDto>

    @GET("api/v1/history/continue")
    suspend fun getContinueWatching(): List<HistoryEntryDto>

    @DELETE("api/v1/history/{id}")
    suspend fun deleteHistoryEntry(@Path("id") id: String)

    @GET("api/v1/history/progress")
    suspend fun getProgressByPath(@Query("path") videoPath: String): VideoProgressResponse

    @POST("api/v1/history/progress")
    suspend fun updateVideoProgress(
        @Query("path") videoPath: String,
        @Body request: PlaybackProgressRequest,
    )
}
