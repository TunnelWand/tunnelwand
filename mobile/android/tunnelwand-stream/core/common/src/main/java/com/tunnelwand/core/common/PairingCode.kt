package com.tunnelwand.core.common

import java.util.Locale

object PairingCode {
    private const val ALLOWED_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val formattedPattern = Regex("^[$ALLOWED_CHARS]{4}-[$ALLOWED_CHARS]{4}$")
    private val compactPattern = Regex("^[$ALLOWED_CHARS]{8}$")

    fun normalize(value: String): String? {
        val code = value.trim()
            .replace("\\s".toRegex(), "")
            .uppercase(Locale.US)

        val formattedCode = if (compactPattern.matches(code)) {
            "${code.take(4)}-${code.drop(4)}"
        } else {
            code
        }

        return formattedCode.takeIf { formattedPattern.matches(it) }
    }

    fun isValid(value: String): Boolean = normalize(value) != null

    const val DISPLAY_PATTERN = "XXXX-XXXX"
}
