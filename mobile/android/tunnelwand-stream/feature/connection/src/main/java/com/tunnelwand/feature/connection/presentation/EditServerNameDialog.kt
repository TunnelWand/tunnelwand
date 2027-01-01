package com.tunnelwand.feature.connection.presentation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tunnelwand.feature.connection.R
import com.tunnelwand.core.designsystem.component.TwButton
import com.tunnelwand.core.designsystem.component.TwOutlinedButton
import com.tunnelwand.core.designsystem.component.TwTextField
import com.tunnelwand.core.designsystem.theme.TwSpacing
import com.tunnelwand.core.model.Server
import com.tunnelwand.feature.connection.ConnectionViewModel

@Composable
fun EditServerNameDialog(
    server: Server,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    viewModel: ConnectionViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(TwSpacing.xl),
            ) {
                Text(
                    text = stringResource(R.string.title_edit_server_name),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                Spacer(Modifier.height(TwSpacing.xl))

                TwTextField(
                    value = uiState.editingServerName,
                    onValueChange = viewModel::updateEditingServerName,
                    label = stringResource(R.string.label_server_name),
                    placeholder = stringResource(R.string.placeholder_server_name),
                )

                Spacer(Modifier.height(TwSpacing.xl))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Spacer(Modifier.weight(1f))
                    TwOutlinedButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = onDismiss,
                    )
                    Spacer(Modifier.width(TwSpacing.sm))
                    TwButton(
                        text = stringResource(R.string.action_save),
                        onClick = {
                            onSave(uiState.editingServerName)
                            onDismiss()
                        },
                        enabled = uiState.editingServerName.isNotBlank(),
                    )
                }
            }
        }
    }
}
