package com.tunnelwand.core.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * Returns a function that requests the runtime `POST_NOTIFICATIONS`
 * permission (Android 13+) the first time it's called, if it isn't already
 * granted -- a no-op on older Android versions and once granted or already
 * denied.
 *
 * Downloads are the first place in the app where a notification is useful
 * (progress/completion), so this is called right when a download actually
 * starts (feature/files' and feature/player's download-initiation code
 * paths) instead of asking upfront during onboarding -- the same contextual
 * pattern onboarding's QRScannerScreen already uses for Camera.
 */
@Composable
fun rememberNotificationPermissionRequester(): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* No UI reflects the result yet; the download proceeds either way. */ }

    return remember(context, launcher) {
        {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
