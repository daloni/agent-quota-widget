package dev.daloni.aqw.app.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun SettingsScreen(showScoped: Boolean, onShowScoped: (Boolean) -> Unit, onPair: () -> Unit, onClear: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Android schedules refreshes about every 15 minutes when connected.")
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Show model-specific windows", Modifier.weight(1f))
            Switch(showScoped, onShowScoped)
        }
        OutlinedButton(onClick = onPair) { Text("Pair collector") }
        TextButton(onClick = { confirm = true }) { Text("Clear app data", color = MaterialTheme.colorScheme.error) }
    }
    if (confirm) {
        AlertDialog(onDismissRequest = { confirm = false },
            title = { Text("Clear app data?") },
            text = { Text("This removes saved credentials, collector pairing and quota history from this device.") },
            confirmButton = { TextButton(onClick = { confirm = false; onClear() }) { Text("Clear data") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } })
    }
}
