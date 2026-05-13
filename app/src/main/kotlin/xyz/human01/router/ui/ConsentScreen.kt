package xyz.human01.router.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun ConsentScreen(
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Before you start", style = MaterialTheme.typography.headlineSmall)
        Text(
            "This app will use your phone's mobile data and internet connection to relay " +
                "web traffic for other users of the human01 network. You will be rewarded " +
                "based on the bandwidth you share (1 MB up/down = 1 token).",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text("What it does:", style = MaterialTheme.typography.titleMedium)
        Text(
            "• Opens an outbound SSH connection to proxy.human01.xyz\n" +
                "• Runs a local SOCKS5 server reachable only through that tunnel\n" +
                "• Other users' web requests exit through your phone's IP\n" +
                "• You can stop it any time from the notification or this app",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text("What it does NOT do:", style = MaterialTheme.typography.titleMedium)
        Text(
            "• It does not route YOUR phone's traffic through anything\n" +
                "• It does not run in stealth — there is always a persistent notification\n" +
                "• It does not require root, accessibility, or VPN permissions",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(8.dp))
        Button(onClick = onAccept, modifier = Modifier.fillMaxWidth()) {
            Text("I understand — continue")
        }
        TextButton(onClick = onDecline, modifier = Modifier.fillMaxWidth()) {
            Text("Not now")
        }
    }
}
