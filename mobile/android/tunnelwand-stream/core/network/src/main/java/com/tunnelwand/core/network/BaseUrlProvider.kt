package com.tunnelwand.core.network

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Provides a dynamic base URL based on the currently active server.
 * Updated when the user connects to a different server.
 */
@Singleton
class BaseUrlProvider @Inject constructor(
    private val certificatePinStore: CertificatePinStore,
) {

    private val _baseUrl = MutableStateFlow(DEFAULT_BASE_URL)
    val baseUrl: StateFlow<String> = _baseUrl.asStateFlow()

    /**
     * Point every subsequent request at [host]:[port], trusting only the
     * certificate whose fingerprint is [certSha256].
     *
     * The URL and the pin are set together, through this one method, on
     * purpose. They were separate before, and two call sites had already
     * drifted — building a `"http://..."` URL by hand and never touching the
     * pin, which both downgraded the connection and left the previous server's
     * pin in place. Taking them as one argument list makes that combination
     * unrepresentable.
     *
     * The scheme is always `https`: the desktop serves TLS, and plaintext
     * would carry bearer tokens and media in the clear across a shared LAN.
     * [certSha256] may be null for a server paired before pinning existed, in
     * which case the pin is cleared and requests fail closed until the user
     * pairs again.
     */
    fun setActiveServer(host: String, port: Int, certSha256: String?) {
        _baseUrl.value = "https://${host.trim().removeSurrounding("/")}:$port"
        certificatePinStore.setPin(certSha256)
    }

    fun getBaseUrl(): String = _baseUrl.value

    companion object {
        /**
         * Placeholder Retrofit is built against; every request is rewritten to
         * the active server by `dynamicDesktopBaseUrlInterceptor`. The scheme
         * must match what that interceptor compares against.
         */
        const val DEFAULT_BASE_URL = "https://localhost:8080"
    }
}
