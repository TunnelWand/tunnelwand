package com.tunnelwand.feature.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tunnelwand.core.designsystem.component.TwTopAppBar
import com.tunnelwand.core.designsystem.theme.TwSpacing

@Composable
fun FeedbackScreen(onBack: () -> Unit) {
    var subject by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    var status by remember { mutableStateOf<Int?>(null) }
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TwTopAppBar(title = stringResource(R.string.label_feedback), showBackButton = true, onBack = onBack)
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(TwSpacing.md),
            verticalArrangement = Arrangement.spacedBy(TwSpacing.md),
        ) {
            Text(
                text = stringResource(R.string.msg_feedback_intro),
                style = MaterialTheme.typography.bodyLarge,
            )
            OutlinedTextField(
                value = subject,
                onValueChange = { subject = it; status = null },
                label = { Text(stringResource(R.string.label_subject)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = body,
                onValueChange = { body = it; status = null },
                label = { Text(stringResource(R.string.label_your_feedback)) },
                minLines = 6,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = {
                    val opened = openFeedbackEmail(context, subject, body)
                    status = if (opened) {
                        R.string.msg_feedback_email_opened
                    } else {
                        R.string.msg_feedback_no_email_app
                    }
                },
                enabled = subject.isNotBlank() && body.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.action_send))
            }
            status?.let {
                Text(
                    text = stringResource(it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Opens the user's email app with the message filled in. False if there is none. */
private fun openFeedbackEmail(context: Context, subject: String, body: String): Boolean {
    val uri = Uri.parse(
        "mailto:support@tunnelwand.com?subject=" + Uri.encode(subject) + "&body=" + Uri.encode(body),
    )
    val intent = Intent(Intent.ACTION_SENDTO, uri)
        .putExtra(Intent.EXTRA_SUBJECT, subject)
        .putExtra(Intent.EXTRA_TEXT, body)
    return runCatching { context.startActivity(intent) }.isSuccess
}
