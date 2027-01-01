package com.tunnelwand.core.data.adapter

import java.io.File

/** Recursive size in bytes; 0 if the file does not exist. */
internal fun sizeOf(file: File): Long {
    if (!file.exists()) return 0L
    if (file.isFile) return file.length()
    return file.listFiles()?.sumOf(::sizeOf) ?: 0L
}

/** Deletes what is inside [directory] and keeps it. False if anything survived. */
internal fun clearContents(directory: File): Boolean {
    val children = directory.listFiles() ?: return true
    // Not `all`, which would stop at the first failure.
    return children.map { it.deleteRecursively() }.all { it }
}
