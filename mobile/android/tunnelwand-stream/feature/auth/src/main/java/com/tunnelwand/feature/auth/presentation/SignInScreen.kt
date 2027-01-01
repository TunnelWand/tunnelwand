package com.tunnelwand.feature.auth.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tunnelwand.core.designsystem.component.TwTextField
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.designsystem.theme.TwSpacing
import com.tunnelwand.feature.auth.AuthViewModel
import com.tunnelwand.feature.auth.R

@Composable
fun SignInScreen(
    onNavigateToCreateAccount: () -> Unit,
    onNavigateToForgotPassword: () -> Unit,
    onSkip: (Boolean) -> Unit,
    onSignInSuccess: (Boolean) -> Unit,
    onBack: () -> Unit,
    viewModel: AuthViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    SignInNotice(uiState.notice)

    LaunchedEffect(uiState.isSignedIn, uiState.hasPairedServer) {
        if (uiState.isSignedIn) onSignInSuccess(uiState.hasPairedServer)
    }

    // An account is optional — Skip proceeds straight to the app (no
    // confirmation step) rather than a "Skip Sign In?" warning screen.
    LaunchedEffect(uiState.isSkipped, uiState.hasPairedServer) {
        if (uiState.isSkipped) onSkip(uiState.hasPairedServer)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TunnelWandTheme.extendedColors.backgroundOnboarding)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = TwSpacing.xl),
    ) {
        // Top bar: Back arrow + Skip
        Spacer(Modifier.height(TwSpacing.md))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = TwIcons.Back,
                    contentDescription = stringResource(R.string.content_description_back),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            TextButton(onClick = viewModel::skipLogin) {
                Text(
                    text = stringResource(R.string.button_skip),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 15.sp,
                )
            }
        }

        Spacer(Modifier.height(TwSpacing.xxxl))

        // User icon
        Box(
            modifier = Modifier
                .size(72.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                .align(Alignment.CenterHorizontally),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = TwIcons.Profile,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp),
            )
        }

        Spacer(Modifier.height(TwSpacing.xl))

        // Title
        Text(
            text = stringResource(R.string.title_welcome_back),
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Spacer(Modifier.height(TwSpacing.xs))
        Text(
            text = stringResource(R.string.subtitle_sign_in),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 15.sp,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )

        Spacer(Modifier.height(TwSpacing.xxxl))

        // Error banner
        if (uiState.error != null) {
            Text(
                text = uiState.error!!,
                color = MaterialTheme.colorScheme.error,
                fontSize = 13.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        MaterialTheme.colorScheme.error.copy(alpha = 0.1f),
                        RoundedCornerShape(8.dp),
                    )
                    .padding(TwSpacing.sm),
            )
            Spacer(Modifier.height(TwSpacing.md))
        }

        // Email field
        AuthFieldLabel(stringResource(R.string.field_label_email))
        Spacer(Modifier.height(TwSpacing.xxs))
        TwTextField(
            value = uiState.email,
            onValueChange = viewModel::updateEmail,
            placeholder = stringResource(R.string.placeholder_email),
            keyboardType = KeyboardType.Email,
            imeAction = ImeAction.Next,
            errorText = uiState.emailError,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(TwSpacing.md))

        // Password field
        AuthFieldLabel(stringResource(R.string.field_label_password))
        Spacer(Modifier.height(TwSpacing.xxs))
        TwTextField(
            value = uiState.password,
            onValueChange = viewModel::updatePassword,
            placeholder = stringResource(R.string.placeholder_password_sign_in),
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Done,
            onImeAction = { viewModel.signIn() },
            visualTransformation = if (uiState.isPasswordVisible)
                VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = if (uiState.isPasswordVisible)
                TwIcons.VisibilityOff else TwIcons.Visibility,
            onTrailingIconClick = viewModel::togglePasswordVisibility,
            errorText = uiState.passwordError,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(TwSpacing.xs))

        // Forgot password link
        TextButton(
            onClick = onNavigateToForgotPassword,
            modifier = Modifier.align(Alignment.End),
        ) {
            Text(
                text = stringResource(R.string.link_forgot_password),
                color = MaterialTheme.colorScheme.primary,
                fontSize = 13.sp,
            )
        }

        Spacer(Modifier.height(TwSpacing.lg))

        // Sign In button
        Button(
            onClick = viewModel::signIn,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            enabled = uiState.isSignInFormValid && !uiState.isLoading,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                disabledContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            ),
        ) {
            if (uiState.isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    color = MaterialTheme.colorScheme.onSurface,
                    strokeWidth = 2.dp,
                )
            } else {
                Text(
                    text = stringResource(R.string.button_sign_in),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        Spacer(Modifier.height(TwSpacing.xl))

        GoogleSignInSection(viewModel = viewModel, enabled = !uiState.isLoading)

        Spacer(Modifier.height(TwSpacing.xl))

        // Bottom link
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = TwSpacing.xxxl),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.text_new_to_tunnelwand),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
            )
            TextButton(onClick = onNavigateToCreateAccount) {
                Text(
                    text = stringResource(R.string.link_create_account),
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

// ── Shared auth UI components ──────────────────────────────────────────────

@Composable
internal fun AuthFieldLabel(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 13.sp,
    )
}
