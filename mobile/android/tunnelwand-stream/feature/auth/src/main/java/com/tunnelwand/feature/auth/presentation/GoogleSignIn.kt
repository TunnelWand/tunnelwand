package com.tunnelwand.feature.auth.presentation

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.tunnelwand.core.model.GoogleSignInChallenge
import com.tunnelwand.core.designsystem.theme.TwSpacing
import com.tunnelwand.feature.auth.AuthViewModel
import com.tunnelwand.feature.auth.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import timber.log.Timber

/** The "or" divider and the Google button of the sign-in and sign-up screens. */
@Composable
internal fun GoogleSignInSection(viewModel: AuthViewModel, enabled: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val noAccount = stringResource(R.string.error_google_signin_no_account)
    val failed = stringResource(R.string.error_google_signin_failed)

    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HorizontalDivider(Modifier.weight(1f))
            Text(
                text = stringResource(R.string.divider_or),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = TwSpacing.md),
            )
            HorizontalDivider(Modifier.weight(1f))
        }

        Spacer(Modifier.height(TwSpacing.xl))

        OutlinedButton(
            onClick = { scope.launch { signInWithGoogle(context, viewModel, noAccount, failed) } },
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_google_g),
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(TwSpacing.sm))
                Text(
                    text = stringResource(R.string.button_continue_google),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 14.sp,
                )
            }
        }
    }
}

/** Shows [notice] in a toast, which stays up after the screen is left. */
@Composable
internal fun SignInNotice(notice: String?) {
    val context = LocalContext.current
    LaunchedEffect(notice) {
        if (notice != null) Toast.makeText(context, notice, Toast.LENGTH_LONG).show()
    }
}

private suspend fun signInWithGoogle(
    context: Context,
    viewModel: AuthViewModel,
    noAccountMessage: String,
    failedMessage: String,
) {
    try {
        val challenge = viewModel.startGoogleSignIn() ?: return
        val idToken = requestIdToken(context, challenge)
        if (idToken == null) {
            viewModel.endGoogleSignIn(failedMessage)
        } else {
            viewModel.signInWithGoogle(idToken, challenge.nonce)
        }
    } catch (e: CancellationException) {
        // The screen went away; the ViewModel may outlive it.
        viewModel.endGoogleSignIn(null)
        throw e
    } catch (e: GetCredentialCancellationException) {
        viewModel.endGoogleSignIn(null)
    } catch (e: NoCredentialException) {
        viewModel.endGoogleSignIn(noAccountMessage)
    } catch (e: GetCredentialException) {
        // Usually the app's package and signing certificate are not registered
        // with Google; see docs/guides/account-setup.md.
        Timber.e(e, "Credential Manager failed")
        viewModel.endGoogleSignIn(failedMessage)
    } catch (e: GoogleIdTokenParsingException) {
        Timber.e(e, "Unreadable Google ID token")
        viewModel.endGoogleSignIn(failedMessage)
    }
}

/**
 * Asks Google, through Credential Manager, for an ID token for the account
 * server's client and nonce. Null if something else came back.
 */
private suspend fun requestIdToken(context: Context, challenge: GoogleSignInChallenge): String? {
    val option = GetSignInWithGoogleOption.Builder(challenge.clientId)
        .setNonce(challenge.nonce)
        .build()
    val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
    val credential = CredentialManager.create(context).getCredential(context, request).credential
    if (credential !is CustomCredential ||
        credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
    ) {
        return null
    }
    return GoogleIdTokenCredential.createFrom(credential.data).idToken
}
