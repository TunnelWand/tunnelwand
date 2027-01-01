package com.tunnelwand.feature.connection.presentation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.tunnelwand.core.designsystem.component.TwToast
import com.tunnelwand.core.designsystem.component.TwToastType
import com.tunnelwand.core.designsystem.theme.TwSpacing
import kotlinx.coroutines.delay

@Composable
fun ServerActionToast(
    message: String?,
    isError: Boolean = false,
    onDismiss: () -> Unit,
) {
    var visible by remember(message) { mutableStateOf(message != null) }

    LaunchedEffect(message) {
        if (message != null) {
            visible = true
            delay(3_000)
            visible = false
            delay(300) // wait for exit animation
            onDismiss()
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        TwToast(
            message = message ?: "",
            visible = visible,
            type = if (isError) TwToastType.Error else TwToastType.Success,
            modifier = Modifier.padding(bottom = TwSpacing.xxxl),
            onDismiss = {
                visible = false
                onDismiss()
            },
        )
    }
}
