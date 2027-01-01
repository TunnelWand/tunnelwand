package com.tunnelwand.core.network.api

import com.tunnelwand.core.network.dto.DocumentDto
import com.tunnelwand.core.network.dto.MergeRequestDto
import okhttp3.MultipartBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path

interface DocumentApi {

    @Multipart
    @POST("api/v1/documents/upload")
    suspend fun uploadPage(@Part file: MultipartBody.Part): DocumentDto

    @GET("api/v1/documents/list")
    suspend fun listDocuments(): List<DocumentDto>

    @DELETE("api/v1/documents/{id}")
    suspend fun deleteDocument(@Path("id") id: Long)

    @POST("api/v1/documents/merge")
    suspend fun mergeDocuments(@Body request: MergeRequestDto): DocumentDto
}
