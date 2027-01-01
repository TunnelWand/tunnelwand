package com.tunnelwand.core.data.download

import android.content.Context
import android.os.Environment
import java.io.File

/** Where downloads live unless the user picked a folder. */
internal fun downloadsDirectory(context: Context): File =
    File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, "downloads")
