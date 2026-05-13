package xyz.human01.router.ui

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import xyz.human01.router.data.Enrollment
import xyz.human01.router.proxy.ProxyState

@Composable
fun StatusScreen(
    enrollment: Enrollment,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onUnenroll: () -> Unit,
) {
    val tunnel by ProxyState.tunnel.collectAsState()

    val up = ProxyState.totalBytesUp.get()
    val down = ProxyState.totalBytesDown.get()
    val sessions = ProxyState.totalSessions.get()
    val tokens = (up + down) / (1024L * 1024L)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(enrollment.name, style = MaterialTheme.typography.headlineSmall)
        Text(
            "${enrollment.proxyHost}:${enrollment.socksPort}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Card {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val dotColor = when {
                    !enabled -> Color(0xFF6B7280)
                    tunnel.connected -> Color(0xFF22C55E)
                    else -> Color(0xFFEAB308)
                }
                androidx.compose.foundation.Canvas(modifier = Modifier.size(12.dp)) {
                    drawCircle(dotColor)
                }
                Spacer(Modifier.size(8.dp))
                val label = when {
                    !enabled -> "Paused"
                    tunnel.connected -> "Connected"
                    else -> "Connecting… (attempt ${tunnel.attempts})"
                }
                Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Switch(checked = enabled, onCheckedChange = onToggle)
            }
        }

        if (tunnel.lastError != null) {
            Text(
                "Last error: ${tunnel.lastError}",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        Card {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                StatRow("Sessions served", sessions.toString())
                StatRow("Uploaded", formatBytes(up))
                StatRow("Downloaded", formatBytes(down))
                StatRow("Tokens (session)", tokens.toString())
            }
        }

        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onUnenroll) { Text("Unenroll this device") }
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun formatBytes(n: Long): String {
    if (n < 1024) return "$n B"
    val u = "KMGT"
    var v = n.toDouble()
    var i = 0
    while (v >= 1024 && i < u.length - 1) { v /= 1024; i++ }
    return String.format("%.2f %sB", v, u[i].toString())
}
