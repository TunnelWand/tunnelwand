package com.tunnelwand.core.data.adapter

import android.net.Uri
import com.tunnelwand.core.common.CertificateFingerprint
import com.tunnelwand.core.common.PairingCode
import com.tunnelwand.core.common.ServerAddress
import com.tunnelwand.core.domain.port.PairingQrDecoder
import com.tunnelwand.core.model.PairingQrPayload
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PairingQrDecoderAdapter @Inject constructor() : PairingQrDecoder {
    override fun parse(rawValue: String): PairingQrPayload? {
        val value = rawValue.trim()
        if (value.isBlank()) return null

        return parseJson(value) ?: parseUri(value)
    }

    private fun parseJson(value: String): PairingQrPayload? {
        if (!value.startsWith("{")) return null

        return runCatching {
            val json = JSONObject(value)
            val portHint = json.optionalPort()
            val address = json.optString("host")
                .ifBlank { json.optString("server_url") }
                .ifBlank { json.optString("url") }
                .ifBlank { json.optString("base_url") }
                .takeIf { it.isNotBlank() }
                ?: return null
            val hostPort = parseAddress(address, portHint)?.takeIf { it.isUsable() } ?: return null
            val pairingCode = json.optString("pairing_code")
                .ifBlank { json.optString("pairingCode") }
                .ifBlank { json.optString("code") }
                .ifBlank { return null }
            val normalizedPairingCode = PairingCode.normalize(pairingCode) ?: return null
            val name = json.optString("name").takeIf { it.isNotBlank() }
            val certSha256 = CertificateFingerprint.normalize(
                json.optString("cert_sha256").ifBlank { json.optString("certSha256") },
            )

            PairingQrPayload(
                host = hostPort.host,
                port = hostPort.port,
                pairingCode = normalizedPairingCode,
                name = name,
                certSha256 = certSha256,
            )
        }.getOrNull()
    }

    private fun parseUri(value: String): PairingQrPayload? {
        return runCatching {
            val uri = Uri.parse(value)
            val portHint = uri.getQueryParameter("port")?.toIntOrNull()
                ?: uri.port.takeIf { it > 0 }
            val queryAddress = uri.getQueryParameter("server_url")
                ?: uri.getQueryParameter("url")
                ?: uri.getQueryParameter("base_url")
                ?: uri.getQueryParameter("host")
            val hostPort = queryAddress
                ?.takeIf { it.isNotBlank() }
                ?.let { parseAddress(it, portHint) }
                ?: parseAddress(uri.host ?: value, portHint)
            if (hostPort == null || !hostPort.isUsable()) return null
            val pairingCode = uri.getQueryParameter("pairing_code")
                ?: uri.getQueryParameter("pairingCode")
                ?: uri.getQueryParameter("code")
                ?: return null
            val normalizedPairingCode = PairingCode.normalize(pairingCode) ?: return null
            val certSha256 = CertificateFingerprint.normalize(
                uri.getQueryParameter("cert_sha256") ?: uri.getQueryParameter("certSha256"),
            )

            PairingQrPayload(
                host = hostPort.host,
                port = hostPort.port,
                pairingCode = normalizedPairingCode,
                certSha256 = certSha256,
            )
        }.getOrNull()
    }

    private fun JSONObject.optionalPort(): Int? {
        val portString = optString("port").takeIf { it.isNotBlank() }
        return portString?.toIntOrNull()
            ?: if (has("port")) optInt("port").takeIf { it > 0 } else null
    }

    private fun parseAddress(value: String, fallbackPort: Int?): HostPort? {
        val address = value.trim()
        if (address.isBlank()) return null

        if (address.contains("://")) {
            val uri = Uri.parse(address)
            val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
            val port = uri.port.takeIf { it > 0 } ?: fallbackPort ?: DEFAULT_PORT
            return HostPort(host = host, port = port)
        }

        val hostPort = address
            .substringBefore("/")
            .substringBefore("?")
        val explicitPort = hostPort.substringAfterLast(":", missingDelimiterValue = "")
            .toIntOrNull()
        val host = if (explicitPort != null) {
            hostPort.substringBeforeLast(":")
        } else {
            hostPort
        }.takeIf { it.isNotBlank() } ?: return null

        return HostPort(
            host = host,
            port = explicitPort ?: fallbackPort ?: DEFAULT_PORT,
        )
    }

    private data class HostPort(
        val host: String,
        val port: Int,
    ) {
        // Same rules as a typed address, so a crafted QR can't smuggle in a
        // host the URL builder would choke on.
        fun isUsable(): Boolean = port in 1..65535 && ServerAddress.isValidHost(host)
    }

    private companion object {
        const val DEFAULT_PORT = 3030
    }
}
