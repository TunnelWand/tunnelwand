package com.tunnelwand.core.designsystem.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tunnelwand.core.designsystem.theme.TwSpacing

@Composable
fun TwCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    contentPadding: Dp = TwSpacing.md,
    elevation: Dp = 1.dp,
    outlined: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (outlined) {
        if (onClick != null) {
            OutlinedCard(
                onClick = onClick,
                modifier = modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.outlinedCardColors(containerColor = containerColor),
            ) {
                Column(modifier = Modifier.padding(contentPadding), content = content)
            }
        } else {
            OutlinedCard(
                modifier = modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.outlinedCardColors(containerColor = containerColor),
            ) {
                Column(modifier = Modifier.padding(contentPadding), content = content)
            }
        }
    } else {
        if (onClick != null) {
            ElevatedCard(
                onClick = onClick,
                modifier = modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                elevation = CardDefaults.elevatedCardElevation(defaultElevation = elevation),
                colors = CardDefaults.elevatedCardColors(containerColor = containerColor),
            ) {
                Column(modifier = Modifier.padding(contentPadding), content = content)
            }
        } else {
            ElevatedCard(
                modifier = modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                elevation = CardDefaults.elevatedCardElevation(defaultElevation = elevation),
                colors = CardDefaults.elevatedCardColors(containerColor = containerColor),
            ) {
                Column(modifier = Modifier.padding(contentPadding), content = content)
            }
        }
    }
}
