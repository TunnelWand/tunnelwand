package com.tunnelwand.core.domain.rule

/**
 * What may be handed to another app to open. File names and types come from the
 * desktop and are not trusted.
 */
object ExternalOpen {

    const val APK_MIME_TYPE = "application/vnd.android.package-archive"

    private val installableExtensions = setOf("apk", "apks", "apkm", "xapk", "aab", "apex", "apkx")

    /** The extension as other software is likely to read it. */
    fun extension(fileName: String): String =
        fileName.trimEnd { it == '.' || it.isWhitespace() }
            .substringAfterLast('.', missingDelimiterValue = "")
            .lowercase()

    /** True for an app package, whichever of its name or claimed type says so. */
    fun isInstallable(fileName: String, claimedMimeType: String): Boolean =
        extension(fileName) in installableExtensions ||
            claimedMimeType.substringBefore(';').trim().equals(APK_MIME_TYPE, ignoreCase = true)
}
