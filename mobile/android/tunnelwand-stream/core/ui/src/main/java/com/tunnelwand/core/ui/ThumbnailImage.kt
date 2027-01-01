package com.tunnelwand.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.compose.LocalPlatformContext
import coil3.compose.SubcomposeAsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.crossfade

/**
 * Async image for video thumbnails with a placeholder and error fallback.
 */
@Composable
fun ThumbnailImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    headers: Map<String, String> = emptyMap(),
) {
    if (url.isNullOrBlank()) {
        ThumbnailPlaceholder(modifier = modifier)
    } else {
        val requestBuilder = ImageRequest.Builder(LocalPlatformContext.current)
            .data(url)
            .crossfade(true)
        if (headers.isNotEmpty()) {
            val networkHeaders = NetworkHeaders.Builder().apply {
                headers.forEach { (name, value) -> set(name, value) }
            }.build()
            requestBuilder.httpHeaders(networkHeaders)
        }

        SubcomposeAsyncImage(
            model = requestBuilder.build(),
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = modifier,
            loading = {
                ThumbnailPlaceholder(modifier = Modifier.fillMaxSize())
            },
            error = {
                ThumbnailPlaceholder(modifier = Modifier.fillMaxSize())
            },
        )
    }
}

@Composable
private fun ThumbnailPlaceholder(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.VideoFile,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
