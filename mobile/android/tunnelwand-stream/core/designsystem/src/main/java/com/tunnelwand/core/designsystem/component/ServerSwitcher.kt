package com.tunnelwand.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Top-bar dropdown that shows the active server and lets the user switch
 * between paired servers. Provide [servers] (id -> label) and the [activeId].
 * When the user picks another entry, [onPick] is invoked with that id.
 *
 * Renders nothing if [servers] is empty.
 */
@Composable
fun TwServerSwitcher(
    servers: List<ServerSwitcherEntry>,
    activeId: String?,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (servers.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    val active = servers.firstOrNull { it.id == activeId } ?: servers.first()

    Box(modifier = modifier) {
        TextButton(onClick = { expanded = true }) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Dns,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = active.label,
                    style = MaterialTheme.typography.labelLarge,
                )
                Icon(
                    imageVector = Icons.Filled.ArrowDropDown,
                    contentDescription = "Switch server",
                )
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            servers.forEach { entry ->
                DropdownMenuItem(
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(entry.label)
                            entry.subtitle?.let {
                                Text(
                                    text = it,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    },
                    leadingIcon = {
                        if (entry.id == active.id) {
                            Icon(Icons.Filled.Check, contentDescription = "Active")
                        } else {
                            Box(modifier = Modifier.width(24.dp))
                        }
                    },
                    onClick = {
                        expanded = false
                        if (entry.id != active.id) onPick(entry.id)
                    },
                )
            }
        }
    }
}

data class ServerSwitcherEntry(
    val id: String,
    val label: String,
    val subtitle: String? = null,
)
