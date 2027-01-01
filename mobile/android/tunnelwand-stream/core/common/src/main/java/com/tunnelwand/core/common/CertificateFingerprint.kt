package com.tunnelwand.core.common

/**
 * Parsing for the desktop's TLS certificate fingerprint as it travels in the
 * pairing QR or is typed/pasted on the manual pairing form.
 *
 * Lives in `core:common` because both the QR parser and the network layer need
 * the same notion of a well-formed fingerprint — if they disagreed, one could
 * accept a value the other treats as "no pin", which fails open.
 */
object CertificateFingerprint {

    /** SHA-256 is 32 bytes, so 64 hex characters. */
    const val HEX_LENGTH = 64

    /** The desktop shows the fingerprint in groups of this many characters. */
    const val GROUP_SIZE = 4

    private const val HEX_DIGITS = "0123456789abcdef"

    /**
     * Normalise a fingerprint written by a human or carried in a QR: tolerates
     * spaces, line breaks, colons, dashes and mixed case, so "AB:CD", "ab-cd"
     * and the desktop's "abcd ef01" groups all work.
     *
     * Returns null for anything that is not exactly 32 bytes of hex. Callers
     * must treat null as **no pin**, never as "accept any certificate" — a
     * malformed fingerprint is a reason to refuse, not to trust broadly.
     */
    fun normalize(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val cleaned = stripSeparators(raw)
        if (cleaned.length != HEX_LENGTH) return null
        if (!cleaned.all { it in HEX_DIGITS }) return null
        return cleaned
    }

    /**
     * What the fingerprint field keeps from typed or pasted text: separators
     * dropped, letters lowercased. Other characters are kept so the user can
     * see a stray one rather than have it silently removed.
     */
    fun stripSeparators(raw: String): String = buildString(raw.length) {
        raw.forEach { if (!isSeparator(it)) append(it.lowercaseChar()) }
    }

    /**
     * [stripSeparators] for an edit in progress: also returns where the
     * cursor at [cursor] in [raw] ends up in the cleaned text.
     */
    fun stripSeparators(raw: String, cursor: Int): Pair<String, Int> {
        val out = StringBuilder(raw.length)
        var newCursor = -1
        raw.forEachIndexed { index, c ->
            if (index == cursor) newCursor = out.length
            if (!isSeparator(c)) out.append(c.lowercaseChar())
        }
        if (newCursor < 0) newCursor = out.length
        return out.toString() to newCursor
    }

    /** Number of characters that count towards the 64 (separators excluded). */
    fun hexDigitCount(input: String): Int = stripSeparators(input).count { it in HEX_DIGITS }

    /** True if [input] has a character that can never be part of a fingerprint. */
    fun hasInvalidCharacters(input: String): Boolean =
        stripSeparators(input).any { it !in HEX_DIGITS }

    /** "abcdef01…" to "abcd ef01 …", the way the desktop's Pair screen shows it. */
    fun group(value: String): String = value.chunked(GROUP_SIZE).joinToString(" ")

    /** Offset in [group]'s output for [offset] in the ungrouped text. */
    fun groupedOffset(offset: Int): Int =
        if (offset <= 0) 0 else offset + (offset - 1) / GROUP_SIZE

    /** Offset in the ungrouped text (of [length] chars) for [offset] in the grouped text. */
    fun ungroupedOffset(offset: Int, length: Int): Int =
        (offset - offset / (GROUP_SIZE + 1)).coerceIn(0, length)

    // Zero-width characters (Unicode "format") sneak in when copying from web pages.
    private fun isSeparator(c: Char): Boolean =
        c.isWhitespace() || c == ':' || c == '-' ||
            Character.getType(c) == Character.FORMAT.toInt()
}
