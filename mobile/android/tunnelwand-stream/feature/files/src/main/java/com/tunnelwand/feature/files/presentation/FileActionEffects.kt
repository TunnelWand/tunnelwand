package com.tunnelwand.feature.files.presentation

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.tunnelwand.core.designsystem.theme.TwSpacing
import com.tunnelwand.core.domain.rule.ExternalOpen
import com.tunnelwand.feature.files.DocumentOpen
import com.tunnelwand.feature.files.DownloadedDocument
import com.tunnelwand.feature.files.FilesViewModel
import com.tunnelwand.feature.files.R
import java.io.File

/** Messages, share sheets and document opening, common to browsing and search. */
@Composable
internal fun FileActionEffects(viewModel: FilesViewModel, snackbarHostState: SnackbarHostState) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val documentOpen by viewModel.documentOpen.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.messages.collect { snackbarHostState.showSnackbar(it) }
    }
    val shareChooserTitle = stringResource(R.string.share_chooser_title)
    LaunchedEffect(Unit) {
        viewModel.shareRequests.collect { request ->
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, request.name)
                putExtra(Intent.EXTRA_TEXT, request.text)
            }
            context.startActivity(
                Intent.createChooser(sendIntent, shareChooserTitle.format(request.name)),
            )
        }
    }

    // Only while this screen is in front: a download that finishes behind the
    // player or another app waits until the user is back.
    LaunchedEffect(documentOpen, lifecycleOwner) {
        val ready = documentOpen as? DocumentOpen.Ready ?: return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (viewModel.documentOpen.value != ready) return@repeatOnLifecycle
            try {
                context.view(ready.document)
                viewModel.finishDocumentOpen()
            } catch (e: ActivityNotFoundException) {
                viewModel.onNoAppFound(ready.document)
            } catch (e: SecurityException) {
                viewModel.onOpenFailed(ready.document)
            } catch (e: IllegalArgumentException) {
                viewModel.onOpenFailed(ready.document)
            }
        }
    }

    when (val state = documentOpen) {
        is DocumentOpen.Downloading -> AlertDialog(
            onDismissRequest = { viewModel.cancelDocumentOpen() },
            // A stray tap outside must not throw the download away.
            properties = DialogProperties(dismissOnClickOutside = false),
            title = { Text(stringResource(R.string.open_downloading_title)) },
            text = {
                Column {
                    Text(state.name)
                    Spacer(Modifier.height(TwSpacing.md))
                    val progress = state.progress
                    if (progress == null) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.cancelDocumentOpen() }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )

        is DocumentOpen.NoApp -> AlertDialog(
            onDismissRequest = { viewModel.finishDocumentOpen() },
            title = { Text(stringResource(R.string.open_no_app_title)) },
            text = { Text(stringResource(R.string.open_no_app_message, state.document.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        try {
                            context.send(state.document)
                            viewModel.finishDocumentOpen()
                        } catch (e: ActivityNotFoundException) {
                            viewModel.onOpenFailed(state.document)
                        } catch (e: IllegalArgumentException) {
                            viewModel.onOpenFailed(state.document)
                        }
                    },
                ) {
                    Text(stringResource(R.string.action_share))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.finishDocumentOpen() }) {
                    Text(stringResource(R.string.action_close))
                }
            },
        )

        else -> Unit
    }
}

/** The type comes from the file name; what the desktop claims is not used. */
private fun mimeTypeOf(name: String): String =
    MimeTypeMap.getSingleton().getMimeTypeFromExtension(ExternalOpen.extension(name))
        ?.takeUnless { it == ExternalOpen.APK_MIME_TYPE }
        ?: "application/octet-stream"

private fun Context.contentUriOf(document: DownloadedDocument): Uri {
    val location = Uri.parse(document.location)
    // A copy in a folder the user picked already has a content URI.
    if (location.scheme == "content") return location
    val file = File(requireNotNull(location.path ?: document.location))
    // Without a display name the other app would see the name on disk, hash prefix and all.
    return FileProvider.getUriForFile(this, "$packageName.files", file, document.name)
}

private fun Context.view(document: DownloadedDocument) {
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(contentUriOf(document), mimeTypeOf(document.name))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    startActivity(intent)
}

private fun Context.send(document: DownloadedDocument) {
    val uri = contentUriOf(document)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mimeTypeOf(document.name)
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri(document.name, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    startActivity(Intent.createChooser(intent, getString(R.string.share_chooser_title, document.name)))
}
