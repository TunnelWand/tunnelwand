package com.tunnelwand.feature.player.presentation

import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tunnelwand.core.designsystem.component.TwTopAppBar
import com.tunnelwand.feature.player.R
import com.tunnelwand.feature.player.ShareViewModel

/**
 * Opens the system share sheet with the video's location in the shared folder,
 * then pops back. Shows a spinner while that is worked out.
 */
@Composable
fun ShareScreen(
    onBack: () -> Unit,
    viewModel: ShareViewModel = hiltViewModel(),
) {
    val shareText by viewModel.shareText.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(shareText) {
        val text = shareText ?: return@LaunchedEffect
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, viewModel.videoName)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooserTitle = context.getString(R.string.share_chooser_title, viewModel.videoName)
        context.startActivity(Intent.createChooser(sendIntent, chooserTitle))
        onBack()
    }

    Scaffold(
        topBar = { TwTopAppBar(title = stringResource(R.string.share), showBackButton = true, onBack = onBack) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    }
}
