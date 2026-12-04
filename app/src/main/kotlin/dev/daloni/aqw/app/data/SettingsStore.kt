package dev.daloni.aqw.app.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import dev.daloni.aqw.model.AgentId
import dev.daloni.aqw.snapshot.PairingUri
import dev.daloni.aqw.snapshot.SinkCoordinates
import dev.daloni.aqw.widget.WidgetConfig
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore by preferencesDataStore("settings")

internal enum class AgentMode { OFF, DIRECT, REMOTE }

internal data class AppSettings(
    val modes: Map<AgentId, AgentMode> = emptyMap(),
    val remote: SinkCoordinates? = null,
    val remoteKid: String? = null,
    val widget: WidgetConfig = WidgetConfig(),
) {
    fun mode(id: AgentId) = modes[id] ?: AgentMode.OFF
}

internal class SettingsStore(context: Context) {
    private val store = context.applicationContext.settingsDataStore
    val settings = store.data.map { preferences ->
        AppSettings(
            modes = preferences.asMap().mapNotNull { (key, value) ->
                if (!key.name.startsWith("mode.")) return@mapNotNull null
                val id = runCatching { AgentId(key.name.removePrefix("mode.")) }.getOrNull()
                val mode = runCatching { AgentMode.valueOf(value as String) }.getOrNull()
                if (id == null || mode == null) null else id to mode
            }.toMap(),
            remote = preferences[remoteUri]?.let(PairingUri::parse)?.sink,
            remoteKid = preferences[kid],
            widget = WidgetConfig(showScoped = preferences[showScoped] ?: true),
        )
    }

    suspend fun setMode(id: AgentId, mode: AgentMode) {
        store.edit { it[stringPreferencesKey("mode.${id.value}")] = mode.name }
    }

    suspend fun setRemote(pairing: PairingUri, agents: Set<AgentId>) {
        store.edit {
            it[remoteUri] = PairingUri(pairing.sink).format()
            if (pairing.kid == null) it.remove(kid) else it[kid] = checkNotNull(pairing.kid)
            agents.forEach { id ->
                val key = stringPreferencesKey("mode.${id.value}")
                if (it[key] == null || it[key] == AgentMode.OFF.name) it[key] = AgentMode.REMOTE.name
            }
        }
    }

    suspend fun setShowScoped(show: Boolean) {
        store.edit { it[showScoped] = show }
    }

    suspend fun clear() { store.edit { it.clear() } }

    private companion object {
        val remoteUri = stringPreferencesKey("remote_uri")
        val kid = stringPreferencesKey("remote_key_id")
        val showScoped = booleanPreferencesKey("widget_show_scoped")
    }
}
