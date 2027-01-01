package com.tunnelwand.core.domain.port

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.model.Document

interface DocumentRepository {

    /** [pageUri] is the platform URI of a scanned image. */
    suspend fun uploadPage(pageUri: String): Result<Document>

    suspend fun listDocuments(): Result<List<Document>>

    suspend fun deleteDocument(id: Long): Result<Unit>

    suspend fun mergeDocuments(ids: List<Long>, title: String): Result<Document>
}
