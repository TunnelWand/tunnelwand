package com.tunnelwand.feature.clips

import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tunnelwand.core.designsystem.component.TwDivider
import com.tunnelwand.core.designsystem.component.TwEmptyState
import com.tunnelwand.core.designsystem.component.TwTopAppBar
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TwSpacing
import com.tunnelwand.core.model.Clip
import kotlin.math.roundToInt

@Composable
fun ClipsListScreen(
    onBack: () -> Unit = {},
    onOpenClip: (String) -> Unit = {},
    viewModel: ClipsListViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    var pendingDeleteId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(Unit) {
        viewModel.openClipRequests.collect { url -> onOpenClip(url) }
    }
    val shareChooserTitle = stringResource(R.string.share_chooser_title)
    LaunchedEffect(Unit) {
        viewModel.shareRequests.collect { request ->
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, request.title)
                putExtra(Intent.EXTRA_TEXT, request.url)
            }
            context.startActivity(
                Intent.createChooser(sendIntent, shareChooserTitle.format(request.title)),
            )
        }
    }
    LaunchedEffect(uiState.errorMessage, uiState.clips.isNotEmpty()) {
        val message = uiState.errorMessage
        if (message != null && uiState.clips.isNotEmpty()) {
            snackbarHostState.showSnackbar(message)
            viewModel.dismissError()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TwTopAppBar(
                title = stringResource(R.string.clips_title),
                showBackButton = true,
                onBack = onBack,
                actionIcon = Icons.Filled.Refresh,
                onActionClick = viewModel::refresh,
                actionContentDescription = stringResource(R.string.content_desc_refresh),
            )
        },
    ) { paddingValues ->
        when {
            uiState.isLoading && uiState.clips.isEmpty() -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }

            uiState.errorMessage != null && uiState.clips.isEmpty() -> TwEmptyState(
                icon = TwIcons.VideoLibrary,
                title = stringResource(R.string.clips_load_error_title),
                subtitle = uiState.errorMessage ?: "",
                modifier = Modifier.padding(paddingValues),
            )

            uiState.clips.isEmpty() -> TwEmptyState(
                icon = TwIcons.VideoLibrary,
                title = stringResource(R.string.clips_empty_title),
                subtitle = stringResource(R.string.clips_empty_subtitle),
                modifier = Modifier.padding(paddingValues),
            )

            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
            ) {
                items(uiState.clips, key = { it.id }) { clip ->
                    ClipRow(
                        clip = clip,
                        onPlay = { viewModel.playClip(clip) },
                        onShare = { viewModel.shareClip(clip) },
                        onDelete = { pendingDeleteId = clip.id },
                    )
                    TwDivider()
                }
            }
        }
    }

    pendingDeleteId?.let { id ->
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            title = { Text(stringResource(R.string.delete_clip_dialog_title)) },
            text = { Text(stringResource(R.string.delete_clip_dialog_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteClip(id)
                        pendingDeleteId = null
                    },
                ) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteId = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun ClipRow(
    clip: Clip,
    onPlay: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    val isCompleted = clip.status.equals("completed", ignoreCase = true)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TwSpacing.md, vertical = TwSpacing.sm),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = clip.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${clip.durationSecs.roundToInt()}s",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "${clip.videoName} · ${clip.status}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End,
        ) {
            TextButton(onClick = onPlay, enabled = isCompleted) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.action_play))
            }
            TextButton(onClick = onShare, enabled = isCompleted) {
                Icon(Icons.Filled.Share, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.action_share))
            }
            TextButton(onClick = onDelete) { Text(stringResource(R.string.action_delete)) }
        }
    }
}
