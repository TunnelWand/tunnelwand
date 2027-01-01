package com.tunnelwand.feature.onboarding.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tunnelwand.core.designsystem.component.TwTextField
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.ui.CertificateFingerprintField
import com.tunnelwand.core.ui.ResizeForKeyboard
import com.tunnelwand.feature.onboarding.R

/**
 * The fields scroll and the error and Connect button sit below them, above
 * the keyboard (imePadding), so Connect and the error stay reachable on
 * small screens and with large fonts.
 *
 * @param isConnecting true while pairing runs and after it succeeded; Connect
 *   and the fields are disabled so a used pairing code is never sent twice.
 */
@Composable
fun ManualIPScreen(
    serverUrl: String,
    pairingCode: String,
    certSha256: String,
    isConnecting: Boolean,
    connectionError: String?,
    onServerUrlChange: (String) -> Unit,
    onPairingCodeChange: (String) -> Unit,
    onCertSha256Change: (String) -> Unit,
    onConnect: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // imePadding below needs adjustResize to see the keyboard on API 26-29.
    ResizeForKeyboard()
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(TunnelWandTheme.extendedColors.backgroundOnboarding)
            .imePadding()
            .padding(horizontal = 24.dp),
    ) {
        // Top bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = TwIcons.Back,
                    contentDescription = stringResource(R.string.content_description_back),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.title_connect_manually),
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            Spacer(Modifier.height(32.dp))

            // Server URL input
            FieldLabel(stringResource(R.string.label_server_address))

            Spacer(Modifier.height(8.dp))

            TwTextField(
                value = serverUrl,
                onValueChange = onServerUrlChange,
                placeholder = stringResource(R.string.placeholder_server_address),
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Next,
                enabled = !isConnecting,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(24.dp))

            // Pairing Code input
            FieldLabel(stringResource(R.string.label_pairing_code))

            Spacer(Modifier.height(8.dp))

            TwTextField(
                value = pairingCode,
                onValueChange = onPairingCodeChange,
                placeholder = stringResource(R.string.placeholder_pairing_code),
                imeAction = ImeAction.Next,
                enabled = !isConnecting,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.hint_pairing_code_source),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(24.dp))

            FieldLabel(stringResource(R.string.label_cert_fingerprint))

            Spacer(Modifier.height(8.dp))

            CertificateFingerprintField(
                value = certSha256,
                onValueChange = onCertSha256Change,
                placeholder = stringResource(R.string.placeholder_cert_fingerprint),
                enabled = !isConnecting,
                onDone = onConnect,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.hint_cert_fingerprint_source),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(16.dp))
        }

        if (connectionError != null) {
            Text(
                text = connectionError,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
            )
        }

        // Connect button
        Button(
            onClick = onConnect,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .height(56.dp),
            enabled = serverUrl.isNotBlank() && !isConnecting,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                disabledContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            ),
        ) {
            if (isConnecting) {
                CircularProgressIndicator(
                    modifier = Modifier.height(24.dp).width(24.dp),
                    color = MaterialTheme.colorScheme.onSurface,
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.status_pairing),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            } else {
                Text(
                    text = stringResource(R.string.button_connect),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text = text,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
