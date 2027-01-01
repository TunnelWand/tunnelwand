package com.tunnelwand.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A malformed fingerprint must normalise to null, and callers must read null
 * as "no pin" — never as "accept anything". These cases are the boundary
 * between the two.
 */
class CertificateFingerprintTest {

    private val valid = "a".repeat(64)

    @Test
    fun `accepts a plain 64-character hex string`() {
        assertEquals(valid, CertificateFingerprint.normalize(valid))
    }

    @Test
    fun `uppercases are normalised to lowercase`() {
        assertEquals(valid, CertificateFingerprint.normalize("A".repeat(64)))
    }

    @Test
    fun `colon-separated and spaced forms are accepted`() {
        val colonised = (1..32).joinToString(":") { "aa" }
        assertEquals(valid, CertificateFingerprint.normalize(colonised))
        assertEquals(valid, CertificateFingerprint.normalize(valid.chunked(8).joinToString(" ")))
    }

    @Test
    fun `rejects a fingerprint of the wrong length`() {
        assertNull(CertificateFingerprint.normalize("a".repeat(63)))
        assertNull(CertificateFingerprint.normalize("a".repeat(65)))
    }

    @Test
    fun `rejects non-hex characters`() {
        assertNull(CertificateFingerprint.normalize("z".repeat(64)))
        assertNull(CertificateFingerprint.normalize("g" + "a".repeat(63)))
    }

    @Test
    fun `rejects null and blank`() {
        assertNull(CertificateFingerprint.normalize(null))
        assertNull(CertificateFingerprint.normalize(""))
        assertNull(CertificateFingerprint.normalize("   "))
    }

    private val real = "734b7d1d9fa09e7c9e0b6aedc7e029f78eac0220d302a0daf3ac02541fa7ba49"

    @Test
    fun `the desktop's groups of four are accepted`() {
        val grouped = real.chunked(4).joinToString(" ")
        assertEquals(real, CertificateFingerprint.normalize(grouped))
        assertEquals(grouped, CertificateFingerprint.group(real))
    }

    @Test
    fun `dashes, line breaks, tabs and upper case are accepted`() {
        assertEquals(real, CertificateFingerprint.normalize(real.chunked(4).joinToString("-")))
        assertEquals(real, CertificateFingerprint.normalize(real.uppercase().chunked(2).joinToString(":")))
        assertEquals(real, CertificateFingerprint.normalize(real.chunked(16).joinToString("\n")))
        assertEquals(real, CertificateFingerprint.normalize("\t " + real.chunked(8).joinToString(" - ") + " \r\n"))
    }

    @Test
    fun `zero-width characters from a copy are ignored`() {
        assertEquals(real, CertificateFingerprint.normalize(real.chunked(4).joinToString("\u200B")))
        assertEquals(real, CertificateFingerprint.normalize("\uFEFF" + real))
    }

    @Test
    fun `separators never make a wrong value pass`() {
        assertNull(CertificateFingerprint.normalize(real.dropLast(1).chunked(4).joinToString(" ")))
        assertNull(CertificateFingerprint.normalize("$real 0"))
        assertNull(CertificateFingerprint.normalize("sha256 $real"))
        assertNull(CertificateFingerprint.normalize(real.replaceRange(10, 11, "g")))
    }

    @Test
    fun `input progress counts hex digits only`() {
        assertEquals(0, CertificateFingerprint.hexDigitCount(""))
        assertEquals(32, CertificateFingerprint.hexDigitCount(real.take(32).chunked(4).joinToString(" ")))
        assertEquals(64, CertificateFingerprint.hexDigitCount(real.uppercase().chunked(2).joinToString(":")))
        assertFalse(CertificateFingerprint.hasInvalidCharacters(real.chunked(4).joinToString("-")))
        assertTrue(CertificateFingerprint.hasInvalidCharacters("abcz"))
    }

    @Test
    fun `stripping keeps the cursor on the same character`() {
        assertEquals("abcdef" to 4, CertificateFingerprint.stripSeparators("AB:CD:EF", 5))
        assertEquals("abcdef" to 6, CertificateFingerprint.stripSeparators("ab cd ef ", 9))
        assertEquals("abcd" to 0, CertificateFingerprint.stripSeparators(" abcd", 0))
    }

    @Test
    fun `grouped offsets map both ways`() {
        // "abcd efgh i": a space after every fourth character.
        val raw = "abcdefghi"
        val grouped = CertificateFingerprint.group(raw)
        assertEquals("abcd efgh i", grouped)
        for (offset in 0..raw.length) {
            val g = CertificateFingerprint.groupedOffset(offset)
            assertTrue(g in 0..grouped.length)
            assertEquals(offset, CertificateFingerprint.ungroupedOffset(g, raw.length))
        }
        assertEquals(4, CertificateFingerprint.ungroupedOffset(5, raw.length))
        assertEquals(raw.length, CertificateFingerprint.ungroupedOffset(grouped.length, raw.length))
    }
}
