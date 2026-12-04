package dev.daloni.aqw.app.ui.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import dev.daloni.aqw.app.R
import dev.daloni.aqw.app.data.AgentMode
import dev.daloni.aqw.app.data.AppSettings
import dev.daloni.aqw.model.AgentId
import dev.daloni.aqw.model.QuotaSnapshot
import dev.daloni.aqw.provider.ProviderRegistry
import androidx.compose.foundation.isSystemInDarkTheme
import dev.daloni.aqw.widget.QuotaLevel
import dev.daloni.aqw.widget.WidgetBar
import dev.daloni.aqw.widget.WidgetState
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeScreen(
    registry: ProviderRegistry,
    state: WidgetState,
    snapshot: QuotaSnapshot?,
    settings: AppSettings,
    onAgent: (AgentId) -> Unit,
    onPair: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onPinWidget: (() -> Unit)?,
) {
    val rows = state.rows.associateBy { it.agentName }
    val quotas = snapshot?.agents.orEmpty().associateBy { it.agentId }
    PullToRefreshBox(isRefreshing = refreshing, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(state.updatedText.ifEmpty { "Choose a data source" }, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = onRefresh) { Text("Refresh") }
                }
            }
            if (settings.remote != null) {
                item {
                    OutlinedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.widget_hint))
                            if (onPinWidget != null) {
                                OutlinedButton(onClick = onPinWidget) { Text(stringResource(R.string.add_widget)) }
                            }
                        }
                    }
                }
            }
            items(registry.all, key = { it.id.value }) { provider ->
                val row = rows[provider.displayName]
                val quota = quotas[provider.id]
                val mode = when (settings.mode(provider.id)) {
                    AgentMode.DIRECT -> "Direct"
                    AgentMode.REMOTE -> "Collector"
                    AgentMode.OFF -> "Off"
                }
                OutlinedCard(onClick = { onAgent(provider.id) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(provider.displayName, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Text(mode, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        row?.badge?.let { Text(it, color = MaterialTheme.colorScheme.tertiary) }
                        quota?.error?.message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                        row?.bars?.forEach { UsageBar(it) }
                    }
                }
            }
            item { OutlinedButton(onClick = onPair) { Text("Pair Mac collector") } }
        }
    }
}

@Composable
private fun UsageBar(bar: WidgetBar) {
    val palette = MaterialTheme.colorScheme
    val left = bar.remaining
    val color = when {
        bar.dimmed || left == null -> palette.onSurfaceVariant
        else -> QuotaLevel.of(left).let { if (isSystemInDarkTheme()) it.night else it.day }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(bar.label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            Text(left?.let { "${it.roundToInt()}% left" } ?: "—", color = color, style = MaterialTheme.typography.labelMedium)
        }
        LinearProgressIndicator(progress = { (left?.toFloat() ?: 0f) / 100f }, modifier = Modifier.fillMaxWidth(), color = color)
        bar.resetText?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = palette.onSurfaceVariant) }
    }
}
