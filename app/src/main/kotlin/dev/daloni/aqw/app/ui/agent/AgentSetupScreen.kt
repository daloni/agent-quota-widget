package dev.daloni.aqw.app.ui.agent

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import dev.daloni.aqw.app.data.AgentMode
import dev.daloni.aqw.model.AgentId
import dev.daloni.aqw.provider.*
import dev.daloni.aqw.providers.claude.ClaudePkceLogin

@Composable
internal fun AgentSetupScreen(
    provider: QuotaProvider,
    mode: AgentMode,
    login: ClaudePkceLogin,
    saveCredentials: (CredentialOwnership, ProviderCredentials, Boolean) -> Unit,
    setMode: (AgentMode) -> Unit,
    exchange: (ClaudePkceLogin.Session, String, Boolean) -> Unit,
) {
    val viewModel = remember(provider) { AgentSetupViewModel(provider.credentialSpec) }
    val context = LocalContext.current
    var fields by remember { mutableStateOf(emptyMap<String, String>()) }
    var blob by remember { mutableStateOf("") }
    var owned by remember { mutableStateOf(false) }
    var clearClipboard by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var session by remember { mutableStateOf<ClaudePkceLogin.Session?>(null) }
    var code by remember { mutableStateOf("") }
    var pasteFile by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(provider.displayName, style = MaterialTheme.typography.headlineSmall)
        Text("Source: ${when (mode) { AgentMode.OFF -> "Off"; AgentMode.DIRECT -> "Direct"; AgentMode.REMOTE -> "Collector" }}")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { setMode(AgentMode.REMOTE) }) { Text("Use collector") }
            if (mode != AgentMode.OFF) TextButton(onClick = { setMode(AgentMode.OFF) }) { Text("Turn off") }
        }
        HorizontalDivider()
        if (provider.id == AgentId.CLAUDE) {
            OutlinedButton(onClick = {
                val started = login.begin()
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(started.authorizeUrl)))
                    session = started
                    problem = null
                } catch (_: Exception) {
                    problem = "Could not open a browser."
                }
            }) { Text("Sign in with Claude") }
            session?.let { started ->
                SecretField(code, { code = it }, "Authorization code")
                Button(onClick = { exchange(started, code, clearClipboard) }, enabled = code.isNotBlank()) { Text("Complete sign-in") }
            }
        }
        if (provider.credentialSpec.importers.isNotEmpty()) {
            TextButton(onClick = { pasteFile = !pasteFile; problem = null }) {
                Text(if (pasteFile) "Enter credentials individually" else "Paste credentials file")
            }
        }
        if (pasteFile) {
            SecretField(blob, { blob = it }, "Credentials file content")
        } else {
            provider.credentialSpec.fields.forEach { field ->
                val label = field.label + if (field.required) "" else " (optional)"
                if (field.secret) {
                    SecretField(fields[field.key].orEmpty(), { fields = fields + (field.key to it) }, label)
                } else {
                    OutlinedTextField(fields[field.key].orEmpty(), { fields = fields + (field.key to it) },
                        modifier = Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false))
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = owned, onCheckedChange = { owned = it })
            Text("Take ownership of pasted credentials")
        }
        if (owned) Text("Refreshing these credentials can invalidate the original CLI login. Use a separate login for this app.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
        ClearClipboardOption(clearClipboard, { clearClipboard = it })
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(onClick = {
            val credentials = if (pasteFile) viewModel.import(blob) else viewModel.fromFields(fields)
            problem = when {
                credentials == null -> "Check the credentials and required fields."
                credentials.extras["auth_mode"] == "api_key" -> "API-key mode has no ChatGPT subscription quota."
                !owned && credentials.accessToken.reveal().isBlank() -> "Read-only mode requires an access token."
                else -> null
            }
            if (credentials != null && problem == null) {
                val ownership = if (owned) CredentialOwnership.OWNED else CredentialOwnership.BORROWED
                saveCredentials(ownership, credentials, clearClipboard)
            }
        }) { Text("Save direct credentials") }
    }
}

@Composable
internal fun SecretField(value: String, onChange: (String) -> Unit, label: String) {
    OutlinedTextField(value, onChange, modifier = Modifier.fillMaxWidth(), label = { Text(label) },
        singleLine = true, visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false))
}

@Composable
internal fun ClearClipboardOption(checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text("Clear clipboard after saving")
    }
}
