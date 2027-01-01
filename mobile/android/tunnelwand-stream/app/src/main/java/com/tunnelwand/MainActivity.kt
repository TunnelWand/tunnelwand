package com.tunnelwand

import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.ui.pip.VideoPipController
import com.tunnelwand.navigation.TunnelWandNavHost
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @OptIn(ExperimentalComposeUiApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            TunnelWandTheme {
                // Expose Compose testTags as resource-ids so UI tests (Maestro)
                // can select elements by a stable id instead of screen coordinates
                // or ambiguous/duplicated visible text.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .semantics { testTagsAsResourceId = true },
                ) {
                    TunnelWandNavHost()
                }
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        VideoPipController.enterIfEnabled(this)
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        VideoPipController.updatePictureInPictureMode(isInPictureInPictureMode)
    }

    override fun onStop() {
        super.onStop()
        // Distinguish "user tapped the PiP close (X)" from "user expanded PiP
        // back to full screen". On close, the activity is stopped right after
        // leaving PiP; on expand it stays resumed. Checking here (not in
        // onPictureInPictureModeChanged) is required because the lifecycle
        // hasn't transitioned to STOPPED yet when that callback fires.
        if (!isInPictureInPictureMode && VideoPipController.consumeRecentPipExit()) {
            VideoPipController.notifyPipClosed()
        }
    }
}
