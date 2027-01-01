package com.tunnelwand.core.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class DocumentDto(
    val id: Long,
    val title: String,
    @SerialName("doc_type") val docType: String,
    @SerialName("file_path") val filePath: String,
    @SerialName("mime_type") val mimeType: String,
    @SerialName("page_count") val pageCount: Int,
    @SerialName("size_bytes") val sizeBytes: Long,
    @SerialName("source_document_ids") val sourceDocumentIds: String? = null,
    val status: String,
    @SerialName("created_at") val createdAt: String,
)

@Serializable
data class MergeRequestDto(
    @SerialName("document_ids") val documentIds: List<Long>,
    val title: String,
)
