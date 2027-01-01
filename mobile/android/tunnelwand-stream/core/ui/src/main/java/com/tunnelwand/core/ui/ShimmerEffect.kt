package com.tunnelwand.core.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * Modifier that applies a shimmer loading animation over the content.
 *
 * Colors default to the theme's surfaceVariant/outline so the shimmer follows
 * the design system; pass explicit colors to override.
 */
fun Modifier.shimmerEffect(
    baseColor: Color? = null,
    highlightColor: Color? = null,
    durationMillis: Int = 1200,
): Modifier = composed {
    val base = baseColor ?: MaterialTheme.colorScheme.surfaceVariant
    val highlight = highlightColor ?: MaterialTheme.colorScheme.outline
    val transition = rememberInfiniteTransition(label = "shimmer")
    val translateAnim by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1000f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMillis, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmer_translate",
    )

    drawWithContent {
        drawContent()
        val brush = Brush.linearGradient(
            colors = listOf(base, highlight, base),
            start = Offset(translateAnim - 200f, 0f),
            end = Offset(translateAnim + 200f, size.height),
        )
        drawRect(brush = brush)
    }
}
