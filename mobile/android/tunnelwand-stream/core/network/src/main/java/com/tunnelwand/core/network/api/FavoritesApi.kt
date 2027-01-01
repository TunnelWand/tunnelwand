package com.tunnelwand.core.network.api

import com.tunnelwand.core.network.dto.FavoriteDto
import com.tunnelwand.core.network.dto.FavoriteStatusResponse
import com.tunnelwand.core.network.dto.FavoriteToggleResponse
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

interface FavoritesApi {

    @GET("api/v1/favorites")
    suspend fun listFavorites(): List<FavoriteDto>

    @GET("api/v1/favorites/status")
    suspend fun checkFavorite(@Query("path") videoPath: String): FavoriteStatusResponse

    @POST("api/v1/favorites")
    suspend fun addFavorite(@Query("path") videoPath: String): FavoriteToggleResponse

    @DELETE("api/v1/favorites")
    suspend fun removeFavorite(@Query("path") videoPath: String): FavoriteToggleResponse
}
