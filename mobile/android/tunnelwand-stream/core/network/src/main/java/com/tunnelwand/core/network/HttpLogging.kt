package com.tunnelwand.core.network

import okhttp3.logging.HttpLoggingInterceptor

/**
 * HTTP logging for every TunnelWand OkHttp client.
 *
 * Release builds log nothing. Debug builds stop at headers, for two reasons:
 * `Level.BODY` reads the whole response into memory before handing it on,
 * which for a video stream or offline download means the entire file; and the
 * pairing and refresh bodies carry the pairing code and both tokens, which no
 * header redaction can reach.
 */
fun createHttpLoggingInterceptor(
    debug: Boolean,
    logger: HttpLoggingInterceptor.Logger = HttpLoggingInterceptor.Logger.DEFAULT,
): HttpLoggingInterceptor {
    // The interceptor prints URLs verbatim, so mask secrets a query string may carry.
    val redactingLogger = HttpLoggingInterceptor.Logger { message ->
        logger.log(message.replace(SECRET_QUERY_PARAMETER, "$1██"))
    }
    return HttpLoggingInterceptor(redactingLogger).apply {
        level = if (debug) HttpLoggingInterceptor.Level.HEADERS else HttpLoggingInterceptor.Level.NONE
        redactHeader("Authorization")
        redactHeader("Cookie")
        redactHeader("Set-Cookie")
    }
}

private val SECRET_QUERY_PARAMETER = Regex("([?&](?:token|code)=)[^&\\s]+")
