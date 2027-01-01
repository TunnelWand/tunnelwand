package com.tunnelwand.core.model

data class Document(
    val id: Long,
    val title: String,
    val docType: String,
    val filePath: String,
    val mimeType: String,
    val pageCount: Int,
    val sizeBytes: Long,
    val sourceDocumentIds: String? = null,
    val status: String,
    val createdAt: String,
)
