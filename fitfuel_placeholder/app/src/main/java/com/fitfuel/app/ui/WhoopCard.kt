package com.fitfuel.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.fitfuel.app.ui.state.WhoopStatus
import com.fitfuel.app.ui.state.WhoopUiState

// Hardware integration: Connect / Sync card for WHOOP on the Daily screen.
@Composable
fun WhoopCard(
    state: WhoopUiState,
    onConnect: () -> Unit,
    onSync: () -> Unit,
    onDisconnect: () -> Unit,
    onCheckAgain: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth().testTag("whoop_card")) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("WHOOP", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.secondary)
            Text(
                text = when (state.status) {
                    WhoopStatus.Connected -> "Connected. Sync to fill in weight, height and calories burned for this day."
                    WhoopStatus.Disconnected -> "Connect your WHOOP to fill in calories burned automatically."
                    WhoopStatus.NotConfigured -> "WHOOP isn't set up on the backend yet. Add WHOOP_CLIENT_ID and WHOOP_CLIENT_SECRET to backend/.env."
                    WhoopStatus.Unavailable -> "Can't check WHOOP right now."
                    WhoopStatus.Unknown -> "Checking WHOOP connection…"
                },
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("whoop_status")
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                when (state.status) {
                    WhoopStatus.Connected -> {
                        Button(
                            onClick = onSync,
                            enabled = !state.isBusy,
                            modifier = Modifier.testTag("whoop_sync"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            )
                        ) { Text(if (state.isBusy) "Syncing…" else "Sync from WHOOP") }
                        TextButton(
                            onClick = onDisconnect,
                            enabled = !state.isBusy,
                            modifier = Modifier.testTag("whoop_disconnect")
                        ) { Text("Disconnect") }
                    }
                    WhoopStatus.Disconnected, WhoopStatus.Unknown, WhoopStatus.Unavailable -> {
                        Button(
                            onClick = onConnect,
                            enabled = !state.isBusy,
                            modifier = Modifier.testTag("whoop_connect")
                        ) { Text("Connect WHOOP") }
                        TextButton(onClick = onCheckAgain, enabled = !state.isBusy) { Text("Check again") }
                    }
                    WhoopStatus.NotConfigured -> {
                        TextButton(onClick = onCheckAgain) { Text("Check again") }
                    }
                }
            }

            state.message?.let { message ->
                Text(message, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("whoop_message"))
            }
        }
    }
}
