package com.tunnelwand.feature.documents

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tunnelwand.core.common.formatFileSize
import com.tunnelwand.core.designsystem.component.TwDivider
import com.tunnelwand.core.designsystem.component.TwEmptyState
import com.tunnelwand.core.designsystem.component.TwTopAppBar
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TwSpacing
import com.tunnelwand.core.model.Document

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentLibraryScreen(
    onScanNew: () -> Unit = {},
    viewModel: DocumentLibraryViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingDeleteId by remember { mutableStateOf<Long?>(null) }
    var showMergeDialog by remember { mutableStateOf(false) }
    var mergeTitle by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        viewModel.refresh()
    }
    LaunchedEffect(uiState.errorMessage, uiState.documents.isNotEmpty()) {
        val message = uiState.errorMessage
        if (message != null && uiState.documents.isNotEmpty()) {
            snackbarHostState.showSnackbar(message)
            viewModel.dismissError()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (uiState.isSelectionMode) {
                TwTopAppBar(
                    title = stringResource(R.string.documents_selected_count, uiState.selectedIds.size),
                    showBackButton = true,
                    onBack = viewModel::clearSelection,
                    actions = {
                        TextButton(
                            onClick = { showMergeDialog = true },
                            enabled = uiState.canMerge && !uiState.isMerging,
                        ) {
                            Text(stringResource(R.string.documents_merge_action))
                        }
                    },
                )
            } else {
                TwTopAppBar(
                    title = stringResource(R.string.documents_title),
                    actionIcon = TwIcons.Refresh,
                    onActionClick = viewModel::refresh,
                    actionContentDescription = stringResource(R.string.documents_refresh_content_description),
                )
            }
        },
        floatingActionButton = {
            if (!uiState.isSelectionMode) {
                FloatingActionButton(onClick = onScanNew) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = stringResource(R.string.documents_scan_new_content_description),
                    )
                }
            }
        },
    ) { paddingValues ->
        when {
            uiState.isLoading && uiState.documents.isEmpty() -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }

            uiState.errorMessage != null && uiState.documents.isEmpty() -> TwEmptyState(
                icon = TwIcons.Image,
                title = stringResource(R.string.documents_load_error_title),
                subtitle = uiState.errorMessage ?: "",
                modifier = Modifier.padding(paddingValues),
            )

            uiState.documents.isEmpty() -> TwEmptyState(
                icon = TwIcons.Image,
                title = stringResource(R.string.documents_empty_title),
                subtitle = stringResource(R.string.documents_empty_subtitle),
                actionLabel = stringResource(R.string.documents_empty_action),
                onAction = onScanNew,
                modifier = Modifier.padding(paddingValues),
            )

            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
            ) {
                items(uiState.documents, key = { it.id }) { document ->
                    DocumentRow(
                        document = document,
                        isSelectionMode = uiState.isSelectionMode,
                        isSelected = document.id in uiState.selectedIds,
                        onClick = {
                            if (uiState.isSelectionMode) {
                                viewModel.toggleSelection(document.id)
                            }
                        },
                        onLongClick = { viewModel.toggleSelection(document.id) },
                        onDelete = { pendingDeleteId = document.id },
                    )
                    TwDivider()
                }
            }
        }
    }

    pendingDeleteId?.let { id ->
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            title = { Text(stringResource(R.string.documents_delete_dialog_title)) },
            text = { Text(stringResource(R.string.documents_delete_dialog_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteDocument(id)
                        pendingDeleteId = null
                    },
                ) {
                    Text(stringResource(R.string.documents_delete_action), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteId = null }) {
                    Text(stringResource(R.string.documents_cancel_action))
                }
            },
        )
    }

    if (showMergeDialog) {
        val defaultMergeTitle = stringResource(R.string.documents_default_merge_title)
        AlertDialog(
            onDismissRequest = { showMergeDialog = false },
            title = { Text(stringResource(R.string.documents_merge_dialog_title)) },
            text = {
                OutlinedTextField(
                    value = mergeTitle,
                    onValueChange = { mergeTitle = it },
                    label = { Text(stringResource(R.string.documents_merge_title_label)) },
                    singleLine = true,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val title = mergeTitle.ifBlank { defaultMergeTitle }
                        viewModel.mergeSelected(title)
                        showMergeDialog = false
                        mergeTitle = ""
                    },
                    enabled = uiState.canMerge,
                ) {
                    Text(stringResource(R.string.documents_merge_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { showMergeDialog = false }) {
                    Text(stringResource(R.string.documents_cancel_action))
                }
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DocumentRow(
    document: Document,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = TwSpacing.md, vertical = TwSpacing.sm),
    ) {
        if (isSelectionMode) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(
                        if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = TwIcons.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Spacer(Modifier.width(TwSpacing.md))
        }
        Icon(
            imageVector = if (document.docType == "merged_pdf") TwIcons.Image else TwIcons.Image,
            contentDescription = null,
            modifier = Modifier.size(32.dp),
        )
        Spacer(Modifier.width(TwSpacing.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = document.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "${stringResource(R.string.documents_page_count, document.pageCount)} · " +
                    "${document.sizeBytes.formatFileSize()} · ${document.status}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!isSelectionMode) {
            TextButton(onClick = onDelete) { Text(stringResource(R.string.documents_delete_action)) }
        }
    }
}
