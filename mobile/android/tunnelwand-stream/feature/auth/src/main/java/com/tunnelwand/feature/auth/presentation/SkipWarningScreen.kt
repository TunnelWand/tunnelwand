package com.tunnelwand.feature.auth.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tunnelwand.core.designsystem.component.TwBottomSheet
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.designsystem.theme.TwSpacing
import com.tunnelwand.feature.auth.AuthViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkipWarningScreen(
    onDismiss: () -> Unit,
    onContinueWithoutAccount: (Boolean) -> Unit,
    onSignIn: () -> Unit,
    viewModel: AuthViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    LaunchedEffect(uiState.isSkipped, uiState.hasPairedServer) {
        if (uiState.isSkipped) onContinueWithoutAccount(uiState.hasPairedServer)
    }

    TwBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = TwSpacing.xl)
                .padding(bottom = TwSpacing.xxxl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(TwSpacing.md))

            // Warning icon
            Icon(
                imageVector = TwIcons.Warning,
                contentDescription = null,
                tint = TunnelWandTheme.extendedColors.warning,
                modifier = Modifier.size(48.dp),
            )

            Spacer(Modifier.height(TwSpacing.xl))

            // Title
            Text(
                text = "Skip Sign In?",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(TwSpacing.sm))

            // Description
            Text(
                text = "Without an account, you won't be able to sync your " +
                        "settings across devices, access cloud features, or " +
                        "participate in Watch Together sessions.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                lineHeight = 20.sp,
                modifier = Modifier.padding(horizontal = TwSpacing.md),
            )

            Spacer(Modifier.height(TwSpacing.xxxl))

            // Limited features list
            FeatureLimitItem("Cloud sync and backup")
            Spacer(Modifier.height(TwSpacing.xs))
            FeatureLimitItem("Watch Together sessions")
            Spacer(Modifier.height(TwSpacing.xs))
            FeatureLimitItem("Cross-device history")
            Spacer(Modifier.height(TwSpacing.xs))
            FeatureLimitItem("Cross-device library sync")

            Spacer(Modifier.height(TwSpacing.xxxl))

            // Sign In primary button
            Button(
                onClick = onSignIn,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Text(
                    text = "Sign In",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Spacer(Modifier.height(TwSpacing.sm))

            // Continue Without Account outline button
            OutlinedButton(
                onClick = {
                    viewModel.skipLogin()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            ) {
                Text(
                    text = "Continue Without Account",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun FeatureLimitItem(text: String) {
    androidx.compose.foundation.layout.Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                RoundedCornerShape(8.dp),
            )
            .padding(horizontal = TwSpacing.md, vertical = TwSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = TwIcons.Close,
            contentDescription = null,
            tint = TunnelWandTheme.extendedColors.warning.copy(alpha = 0.7f),
            modifier = Modifier.size(16.dp),
        )
        androidx.compose.foundation.layout.Spacer(Modifier.padding(start = TwSpacing.sm))
        Text(
            text = text,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
        )
    }
}
