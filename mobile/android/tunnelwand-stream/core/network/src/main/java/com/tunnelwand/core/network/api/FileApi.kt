package com.tunnelwand.core.network.api

import com.tunnelwand.core.network.dto.BrowseResponse
import com.tunnelwand.core.network.dto.VideoInfoResponse
import com.tunnelwand.core.network.dto.VideoListResponse
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface FileApi {

    @GET("api/v1/browse")
    suspend fun browse(
        @Query("path") path: String? = null,
        @Query("root") root: String? = null,
    ): BrowseResponse

    @GET("api/v1/videos")
    suspend fun listVideos(): VideoListResponse

    @GET("api/v1/videos/search")
    suspend fun searchVideos(@Query("q") query: String): VideoListResponse

    @GET("api/v1/videos/{id}")
    suspend fun getVideoById(@Path("id") id: String): VideoInfoResponse
}
