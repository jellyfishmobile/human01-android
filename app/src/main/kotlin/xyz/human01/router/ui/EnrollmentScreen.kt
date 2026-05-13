package xyz.human01.router.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun EnrollmentScreen(
    prefilledToken: String?,
    busy: Boolean,
    lastError: String?,
    onEnroll: (token: String) -> Unit,
    onQrClick: () -> Unit,
) {
    var token by remember { mutableStateOf(prefilledToken.orEmpty()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Enroll this device", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Paste the enrollment token from your admin, or scan the QR code shown in the operator dashboard.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = token,
                onValueChange = { token = it.trim() },
                label = { Text("Token") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onQrClick) {
                Icon(Icons.Outlined.QrCode2, contentDescription = "Scan QR (coming soon)")
            }
        }
        Spacer(Modifier.height(4.dp))
        Button(
            onClick = { onEnroll(token) },
            enabled = !busy && token.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (busy) CircularProgressIndicator(modifier = Modifier.height(20.dp))
            else Text("Enroll")
        }
        if (lastError != null) {
            Text(lastError, color = MaterialTheme.colorScheme.error)
        }
    }
}
