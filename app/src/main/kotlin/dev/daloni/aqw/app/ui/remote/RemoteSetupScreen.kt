package dev.daloni.aqw.app.ui.remote

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.daloni.aqw.app.ui.agent.ClearClipboardOption
import dev.daloni.aqw.app.ui.agent.SecretField
import dev.daloni.aqw.provider.Secret
import dev.daloni.aqw.snapshot.PairingUri
import dev.daloni.aqw.snapshot.SinkCoordinates

@Composable
internal fun RemoteSetupScreen(initial: String, onSave: (PairingUri, Secret?, Boolean) -> Unit) {
    var pairingText by remember { mutableStateOf(initial) }
    var manual by remember { mutableStateOf(false) }
    var type by remember { mutableStateOf("Gist") }
    var address by remember { mutableStateOf("") }
    var server by remember { mutableStateOf("https://ntfy.sh") }
    var key by remember { mutableStateOf("") }
    var kid by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var clearClipboard by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = { manual = !manual; problem = false }) {
            Text(if (manual) "Paste a pairing link" else "Configure manually")
        }
        if (manual) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Gist", "HTTPS", "ntfy").forEach { name ->
                    FilterChip(selected = type == name, onClick = { type = name; address = "" }, label = { Text(name) })
                }
            }
            val label = when (type) { "Gist" -> "Gist ID"; "ntfy" -> "ntfy topic"; else -> "Snapshot HTTPS URL" }
            OutlinedTextField(address, { address = it }, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true)
            if (type == "ntfy") OutlinedTextField(server, { server = it }, Modifier.fillMaxWidth(),
                label = { Text("ntfy server") }, singleLine = true)
            SecretField(key, { key = it }, "Encryption key (optional)")
            if (key.isNotBlank()) OutlinedTextField(kid, { kid = it }, Modifier.fillMaxWidth(),
                label = { Text("Encryption key ID") }, singleLine = true)
        } else {
            Text("Run aqw-collector pair on your Mac and paste the aqw://pair link here.")
            SecretField(pairingText, { pairingText = it }, "Pairing link")
        }
        SecretField(token, { token = it }, "Read access token (optional)")
        ClearClipboardOption(clearClipboard, { clearClipboard = it })
        if (problem) Text("Check the pairing link or the collector settings.", color = MaterialTheme.colorScheme.error)
        Button(onClick = {
            val pairing = if (!manual) PairingUri.parse(pairingText) else runCatching {
                val coordinates = when (type) {
                    "Gist" -> SinkCoordinates.Gist(address.trim())
                    "ntfy" -> SinkCoordinates.Ntfy(server.trim(), address.trim())
                    else -> SinkCoordinates.Http(address.trim())
                }
                val secret = key.trim().takeIf(String::isNotEmpty)?.let(::Secret)
                PairingUri(coordinates, secret, if (secret == null) null else kid.trim())
            }.getOrNull()
            problem = pairing == null
            if (pairing != null) onSave(pairing, token.trim().takeIf(String::isNotEmpty)?.let(::Secret), clearClipboard)
        }) { Text("Save collector") }
    }
}
