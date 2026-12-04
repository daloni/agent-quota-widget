package dev.daloni.aqw.app.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.daloni.aqw.app.AqwApplication
import dev.daloni.aqw.app.R
import dev.daloni.aqw.app.data.*
import dev.daloni.aqw.app.ui.agent.AgentSetupScreen
import dev.daloni.aqw.app.ui.home.HomeScreen
import dev.daloni.aqw.app.ui.home.HomeViewModel
import dev.daloni.aqw.app.ui.remote.RemoteSetupScreen
import dev.daloni.aqw.app.ui.settings.SettingsScreen
import dev.daloni.aqw.app.ui.theme.AqwTheme
import dev.daloni.aqw.model.AgentId
import dev.daloni.aqw.widget.QuotaWidgetReceiver
import dev.daloni.aqw.widget.WidgetState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var screen by mutableStateOf<Screen>(Screen.Home)
    private var incomingPairing by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        acceptPairing(intent)
        setContent { AqwTheme { Content() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        acceptPairing(intent)
    }

    private fun acceptPairing(intent: Intent?) {
        val link = intent?.data
        if (intent?.action == Intent.ACTION_VIEW && link?.scheme == "aqw" && link.host == "pair") {
            incomingPairing = link.toString()
            navigate(Screen.Remote)
            intent.data = null
        }
    }

    private fun navigate(target: Screen) {
        if (target is Screen.Agent || target == Screen.Remote) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        screen = target
        if (target != Screen.Remote) incomingPairing = ""
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun Content() {
        val container = (application as AqwApplication).container
        val loadedSettings: AppSettings? by container.settings.settings.collectAsStateWithLifecycle(null)
        val settings = loadedSettings ?: AppSettings()
        val unconfigured = settings.remote == null && settings.modes.values.all { it == AgentMode.OFF }
        var directSelected by rememberSaveable { mutableStateOf(false) }
        val widgetManager = getSystemService(AppWidgetManager::class.java)
        val pinWidget: (() -> Unit)? = if (widgetManager?.isRequestPinAppWidgetSupported == true) {
            { widgetManager.requestPinAppWidget(ComponentName(this, QuotaWidgetReceiver::class.java), null, null) }
        } else null
        val widget by container.widgetState.collectAsStateWithLifecycle(WidgetState())
        val snapshot by container.repository.snapshot.collectAsStateWithLifecycle(null)
        val home = remember { HomeViewModel(this@MainActivity) }
        val refreshing by home.refreshing.collectAsStateWithLifecycle(false)
        val notifications = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        val current = screen
        fun save(clearClipboard: Boolean = false, change: suspend () -> Unit) {
            scope.launch {
                try {
                    change()
                    if (clearClipboard) clearClipboard()
                    navigate(Screen.Home)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (lost: dev.daloni.aqw.datasource.direct.CredentialsLostException) {
                    notifications.showSnackbar(lost.message.orEmpty())
                } catch (_: Exception) {
                    notifications.showSnackbar("Could not save your settings or complete sign-in.")
                }
            }
        }
        BackHandler(current != Screen.Home || (unconfigured && directSelected)) {
            if (current == Screen.Home) directSelected = false else navigate(Screen.Home)
        }
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(current.title) },
                    navigationIcon = {
                        if (current != Screen.Home) TextButton(onClick = { navigate(Screen.Home) }) { Text("Back") }
                    },
                    actions = {
                        if (current == Screen.Home) {
                            TextButton(onClick = { navigate(Screen.Settings) }) { Text("Settings") }
                        }
                    },
                )
            },
            snackbarHost = { SnackbarHost(notifications) },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                when (current) {
                    Screen.Home -> when {
                        loadedSettings == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                        unconfigured && !directSelected -> Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(stringResource(R.string.onboarding_summary), style = MaterialTheme.typography.bodyLarge)
                            Button(onClick = { navigate(Screen.Remote) }) { Text(stringResource(R.string.connect_mac)) }
                            OutlinedButton(onClick = { directSelected = true }) { Text(stringResource(R.string.direct_mode)) }
                        }
                        else -> HomeScreen(
                            registry = container.registry, state = widget, snapshot = snapshot, settings = settings,
                            onAgent = { navigate(Screen.Agent(it)) }, onPair = { navigate(Screen.Remote) },
                            refreshing = refreshing, onRefresh = home::refresh, onPinWidget = pinWidget,
                        )
                    }
                    is Screen.Agent -> {
                        val provider = container.registry[current.id]
                        if (provider != null) key(provider.id) {
                            AgentSetupScreen(
                                provider = provider, mode = settings.mode(provider.id), login = container.claudeLogin,
                                saveCredentials = { owner, credentials, clear ->
                                    save(clear) { container.saveCredentials(provider.id, owner, credentials) }
                                },
                                setMode = { mode -> save { container.setMode(provider.id, mode) } },
                                exchange = { session, code, clear ->
                                    save(clear) {
                                        val credential = container.claudeLogin.exchange(session, code)
                                        container.saveCredentials(provider.id, dev.daloni.aqw.provider.CredentialOwnership.OWNED, credential)
                                    }
                                },
                            )
                        }
                    }
                    Screen.Remote -> key(incomingPairing) {
                        RemoteSetupScreen(incomingPairing) { pairing, token, clear ->
                            save(clear) { container.savePairing(pairing, token) }
                        }
                    }
                    Screen.Settings -> SettingsScreen(
                        showScoped = settings.widget.showScoped,
                        onShowScoped = { scope.launch { container.setShowScoped(it) } },
                        onPair = { navigate(Screen.Remote) },
                        onClear = { save { container.clear() } },
                    )
                }
            }
        }
    }

    private fun clearClipboard() {
        val clipboard = getSystemService(ClipboardManager::class.java)
        if (Build.VERSION.SDK_INT >= 28) clipboard.clearPrimaryClip()
        else clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
    }

    private sealed interface Screen {
        val title: String

        data object Home : Screen { override val title = "Agent Quota" }
        data class Agent(val id: AgentId) : Screen { override val title = "Agent setup" }
        data object Remote : Screen { override val title = "Pair collector" }
        data object Settings : Screen { override val title = "Settings" }
    }
}
