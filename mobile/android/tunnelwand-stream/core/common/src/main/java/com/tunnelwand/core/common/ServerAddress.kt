package com.tunnelwand.core.common

/**
 * A host and port typed by hand ("192.168.1.5", "192.168.1.5:3030",
 * "https://pc.local:3030/"). Pure Kotlin so both the onboarding and the
 * connect-hub manual forms share one parser and it is unit-testable.
 */
data class ServerAddress(val host: String, val port: Int) {
    companion object {
        const val DEFAULT_PORT = 3030

        private const val MAX_HOST_LENGTH = 253
        private const val MAX_LABEL_LENGTH = 63

        fun parse(raw: String, defaultPort: Int = DEFAULT_PORT): ServerAddress? {
            var value = raw.trim()
            if (value.isEmpty()) return null
            value = value.substringAfter("://", value)
            value = value.substringBefore('/').substringBefore('?').substringBefore('#')
            if (value.isEmpty() || value.any { it.isWhitespace() }) return null

            val host: String
            val port: Int
            val colon = value.lastIndexOf(':')
            if (colon >= 0 && value.indexOf(':') == colon) {
                host = value.substring(0, colon)
                val portText = value.substring(colon + 1)
                port = if (portText.isEmpty()) defaultPort else portText.toIntOrNull() ?: return null
            } else if (colon >= 0) {
                return null // IPv6 literals are not supported: the desktop listens on IPv4 only
            } else {
                host = value
                port = defaultPort
            }
            if (port !in 1..65535) return null
            val cleanHost = host.removeSuffix(".")
            if (!isValidHost(cleanHost)) return null
            return ServerAddress(cleanHost, port)
        }

        /**
         * True for a dotted IPv4 address or a DNS-style host name. Anything
         * else (brackets, '%', '@', IPv6 literals, empty labels) is refused
         * here so it never reaches the URL builder.
         */
        fun isValidHost(host: String): Boolean {
            if (host.isEmpty() || host.length > MAX_HOST_LENGTH) return false
            val labels = host.split('.')
            // All-numeric means the user meant an IPv4 address, so it has to be one.
            if (labels.all { label -> label.isNotEmpty() && label.all { it in '0'..'9' } }) {
                return isValidIpv4(labels)
            }
            return labels.all(::isValidLabel)
        }

        private fun isValidIpv4(parts: List<String>): Boolean =
            parts.size == 4 && parts.all { part ->
                part.length <= 3 && (part.toIntOrNull() ?: -1) in 0..255
            }

        private fun isValidLabel(label: String): Boolean {
            if (label.isEmpty() || label.length > MAX_LABEL_LENGTH) return false
            if (label.first() == '-' || label.last() == '-') return false
            return label.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' || it == '_' }
        }
    }
}
