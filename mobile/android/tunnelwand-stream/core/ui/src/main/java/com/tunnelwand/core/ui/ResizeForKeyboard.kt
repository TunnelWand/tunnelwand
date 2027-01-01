package com.tunnelwand.core.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.Window
import android.view.WindowManager.LayoutParams
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import java.util.WeakHashMap

/**
 * Puts the window in adjustResize while this is in the composition, so
 * `Modifier.imePadding()` works on every API level. On API 26-29 the
 * keyboard inset is only reported in adjustResize, and the default mode
 * pans the window, which on newer APIs adds to the padding.
 *
 * Scoped to the screens that pad for the keyboard instead of set in the
 * manifest: other screens (chat) don't pad and rely on the default.
 */
@Composable
fun ResizeForKeyboard() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = view.context.findActivity()?.window
        window?.let(SoftInputResize::acquire)
        onDispose { window?.let(SoftInputResize::release) }
    }
}

/**
 * Counts screens per window, so two of them overlapping during a navigation
 * transition restore the original mode once, after the last one leaves.
 */
private object SoftInputResize {
    private class Hold(val original: Int) {
        var count = 0
    }

    private val holds = WeakHashMap<Window, Hold>()

    fun acquire(window: Window) {
        val hold = holds.getOrPut(window) {
            Hold(window.attributes.softInputMode and (LayoutParams.SOFT_INPUT_MASK_STATE or LayoutParams.SOFT_INPUT_MASK_ADJUST))
        }
        hold.count++
        if (hold.count == 1) {
            @Suppress("DEPRECATION") // Still what makes API 26-29 report the keyboard inset.
            val resize = LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            window.setSoftInputMode((hold.original and LayoutParams.SOFT_INPUT_MASK_ADJUST.inv()) or resize)
        }
    }

    fun release(window: Window) {
        val hold = holds[window] ?: return
        hold.count--
        if (hold.count <= 0) {
            holds.remove(window)
            window.setSoftInputMode(hold.original)
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
