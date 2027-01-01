package com.tunnelwand.core.data.adapter

import android.content.Context
import android.net.Uri
import com.tunnelwand.core.common.Result
import com.tunnelwand.core.database.dao.ServerDao
import com.tunnelwand.core.domain.port.DocumentRepository
import com.tunnelwand.core.model.Document
import com.tunnelwand.core.network.BaseUrlProvider
import com.tunnelwand.core.network.TokenManager
import com.tunnelwand.core.network.api.DocumentApi
import com.tunnelwand.core.network.dto.DocumentDto
import com.tunnelwand.core.network.dto.MergeRequestDto
import com.tunnelwand.core.network.safeApiCall
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody

@Singleton
class DocumentRepositoryAdapter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val documentApi: DocumentApi,
    private val serverDao: ServerDao,
    private val baseUrlProvider: BaseUrlProvider,
    private val tokenManager: TokenManager,
) : DocumentRepository {

    override suspend fun uploadPage(pageUri: String): Result<Document> {
        return safeApiCall {
            ensureActiveServer()
            val page = Uri.parse(pageUri)
            val mimeType = context.contentResolver.getType(page) ?: "image/jpeg"
            val extension = if (mimeType.contains("png")) "png" else "jpg"
            val tempFile = File.createTempFile("scan_", ".$extension", context.cacheDir)
            try {
                page.copyInto(tempFile)
                val body = tempFile.asRequestBody(mimeType.toMediaTypeOrNull())
                documentApi.uploadPage(
                    MultipartBody.Part.createFormData("file", tempFile.name, body),
                ).toDomain()
            } finally {
                // The copy is only needed for the request.
                tempFile.delete()
            }
        }
    }

    override suspend fun listDocuments(): Result<List<Document>> {
        return safeApiCall {
            ensureActiveServer()
            documentApi.listDocuments().map { it.toDomain() }
        }
    }

    override suspend fun deleteDocument(id: Long): Result<Unit> {
        return safeApiCall {
            ensureActiveServer()
            documentApi.deleteDocument(id)
        }
    }

    override suspend fun mergeDocuments(ids: List<Long>, title: String): Result<Document> {
        return safeApiCall {
            ensureActiveServer()
            documentApi.mergeDocuments(MergeRequestDto(documentIds = ids, title = title)).toDomain()
        }
    }

    private suspend fun ensureActiveServer() {
        val activeServer = serverDao.getActiveServer()
            ?: throw IllegalStateException("No paired desktop server found. Pair with the desktop app first.")
        baseUrlProvider.setActiveServer(activeServer.host, activeServer.port, activeServer.certSha256)
        activeServer.authToken
            ?.takeIf { it.isNotBlank() }
            ?.let { tokenManager.setToken(it) }
            ?: tokenManager.clearToken()
    }

    /**
     * Scanned pages come from ML Kit's document scanner as `content://` URIs
     * that OkHttp's multipart writer can't stream directly.
     */
    private fun Uri.copyInto(file: File) {
        context.contentResolver.openInputStream(this)?.use { input ->
            file.outputStream().use { output -> input.copyTo(output) }
        } ?: throw IllegalStateException("Unable to read scanned page")
    }

    private fun DocumentDto.toDomain(): Document = Document(
        id = id,
        title = title,
        docType = docType,
        filePath = filePath,
        mimeType = mimeType,
        pageCount = pageCount,
        sizeBytes = sizeBytes,
        sourceDocumentIds = sourceDocumentIds,
        status = status,
        createdAt = createdAt,
    )
}
