package com.tunnelwand.core.network

import kotlin.coroutines.cancellation.CancellationException
import com.tunnelwand.core.common.Result
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import retrofit2.HttpException
import timber.log.Timber
import java.io.IOException

/**
 * Wraps a suspend API call in a try/catch and returns a [Result].
 */
suspend fun <T> safeApiCall(
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    apiCall: suspend () -> T,
): Result<T> {
    return withContext(dispatcher) {
        try {
            Result.Success(apiCall())
        } catch (e: CancellationException) {
            // Not a failure: a cancelled caller must stay cancelled.
            throw e
        } catch (e: IOException) {
            Timber.e(e, "Network error")
            Result.Error(e, "Network error: ${e.message}")
        } catch (e: HttpException) {
            Timber.e(e, "HTTP error: ${e.code()}")
            Result.Error(e, e.readServerErrorMessage())
        } catch (e: Exception) {
            Timber.e(e, "Unexpected error")
            Result.Error(e, e.message)
        }
    }
}

private fun HttpException.readServerErrorMessage(): String {
    val body = response()?.errorBody()?.string()?.trim()
    val serverMessage = body
        ?.takeIf { it.isNotBlank() }
        ?.let { raw ->
            runCatching {
                val json = JSONObject(raw)
                json.optString("error")
                    .ifBlank { json.optString("message") }
                    .ifBlank { null }
            }.getOrNull() ?: raw.take(240)
        }

    return serverMessage ?: "Server error: ${code()} ${message()}"
}
