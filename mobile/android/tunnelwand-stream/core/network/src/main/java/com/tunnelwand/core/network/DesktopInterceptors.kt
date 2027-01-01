package com.tunnelwand.core.network

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/**
 * The stored or typed desktop address can't be turned into a URL.
 *
 * An IOException on purpose: OkHttp hands IOExceptions to the caller, but
 * rethrows anything else on its dispatcher thread, which kills the app.
 */
class InvalidServerAddressException(address: String, cause: Throwable? = null) :
    IOException("Invalid server address: $address", cause)

/**
 * Points requests built against [BaseUrlProvider.DEFAULT_BASE_URL] at the
 * active desktop. Requests to any other host pass through untouched.
 */
class DesktopBaseUrlInterceptor(
    private val baseUrlProvider: BaseUrlProvider,
) : Interceptor {

    private val placeholder: HttpUrl = BaseUrlProvider.DEFAULT_BASE_URL.toHttpUrl()

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val url = original.url
        val isPlaceholder = url.scheme == placeholder.scheme &&
            url.host == placeholder.host &&
            url.port == placeholder.port
        if (!isPlaceholder) return chain.proceed(original)

        val active = baseUrlProvider.getBaseUrl()
        val rewritten = try {
            val target = active.toHttpUrlOrNull() ?: throw InvalidServerAddressException(active)
            url.newBuilder()
                .scheme(target.scheme)
                .host(target.host)
                .port(target.port)
                .build()
        } catch (e: InvalidServerAddressException) {
            throw e
        } catch (e: RuntimeException) {
            throw InvalidServerAddressException(active, e)
        }
        return chain.proceed(original.newBuilder().url(rewritten).build())
    }
}
