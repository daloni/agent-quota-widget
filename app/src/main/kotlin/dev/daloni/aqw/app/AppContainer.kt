package dev.daloni.aqw.app

import android.content.Context
import androidx.glance.appwidget.updateAll
import dev.daloni.aqw.app.data.*
import dev.daloni.aqw.app.work.WorkScheduler
import dev.daloni.aqw.datasource.direct.*
import dev.daloni.aqw.datasource.remote.RemoteConfig
import dev.daloni.aqw.datasource.remote.RemoteSnapshotDataSource
import dev.daloni.aqw.http.*
import dev.daloni.aqw.model.AgentId
import dev.daloni.aqw.provider.*
import dev.daloni.aqw.providers.BuiltInProviders
import dev.daloni.aqw.providers.claude.ClaudePkceLogin
import dev.daloni.aqw.snapshot.*
import dev.daloni.aqw.snapshot.gist.GistReader
import dev.daloni.aqw.snapshot.http.HttpReader
import dev.daloni.aqw.snapshot.ntfy.NtfyReader
import dev.daloni.aqw.widget.QuotaGlanceWidget
import dev.daloni.aqw.widget.toWidgetState
import java.net.URI
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock

internal class AppContainer(private val context: Context) {
    val registry = BuiltInProviders.registry()
    val settings = SettingsStore(context)
    private val local = DataStoreSnapshotStore(context)
    private val transport = OkHttpTransport(defaultUserAgent = userAgent("Android"))
    private val vault: CredentialVault = TinkCredentialVault(context)
    private val mutex = Mutex()
    private var remoteIdentity: Pair<String, String?>? = null
    private var remoteSource: RemoteSnapshotDataSource? = null
    private val direct = DirectDataSource(registry, vault, transport, enabled = {
        settings.settings.first().modes.filterValues { it == AgentMode.DIRECT }.keys
    }, previous = { local.snapshot.first() })
    val repository = QuotaRepository(local, { settings.settings.first() }, registry, direct, ::makeRemote)
    val claudeLogin = ClaudePkceLogin(transport)
    val widgetState = combine(repository.snapshot, settings.settings) { snapshot, prefs ->
        toWidgetState(snapshot, Clock.System.now(), config = prefs.widget)
    }

    suspend fun refresh(): Boolean {
        val result = mutex.withLock { repository.refresh() }
        QuotaGlanceWidget().updateAll(context)
        return result
    }

    suspend fun setMode(id: AgentId, mode: AgentMode) = update {
        settings.setMode(id, mode)
        repository.remove(setOf(id))
    }

    suspend fun saveCredentials(id: AgentId, ownership: CredentialOwnership, credentials: ProviderCredentials) = update {
        val retained = if (ownership == CredentialOwnership.OWNED) credentials else credentials.copy(refreshToken = null)
        vault.write(id, StoredCredential.from(ownership, retained))
        settings.setMode(id, AgentMode.DIRECT)
        repository.remove(setOf(id))
    }

    suspend fun savePairing(pairing: PairingUri, readToken: Secret?) = update {
        val ids = registry.all.map { it.id }.toSet()
        val previous = settings.settings.first()
        if (pairing.key != null || readToken != null) {
            vault.write(RemoteConfig.CREDENTIAL_ID, StoredCredential.from(CredentialOwnership.BORROWED,
                ProviderCredentials(pairing.key ?: Secret(""), readToken)))
        } else {
            vault.delete(RemoteConfig.CREDENTIAL_ID)
        }
        settings.setRemote(pairing, ids)
        remoteIdentity = null
        remoteSource = null
        repository.remove(ids.filter { previous.mode(it) != AgentMode.DIRECT }.toSet())
    }

    suspend fun setShowScoped(show: Boolean) {
        settings.setShowScoped(show)
        QuotaGlanceWidget().updateAll(context)
    }

    suspend fun clear() = update {
        vault.clear()
        settings.clear()
        repository.clear()
        remoteIdentity = null
        remoteSource = null
    }

    private suspend fun update(block: suspend () -> Unit) {
        mutex.withLock { block() }
        QuotaGlanceWidget().updateAll(context)
        WorkScheduler.refreshNow(context)
    }

    private fun makeRemote(prefs: AppSettings): RemoteSnapshotDataSource? {
        val coordinates = prefs.remote ?: return null
        val identity = PairingUri(coordinates).format() to prefs.remoteKid
        if (identity == remoteIdentity) return remoteSource
        val hosts = when (coordinates) {
            is SinkCoordinates.Gist -> setOf("api.github.com", "gist.githubusercontent.com")
            is SinkCoordinates.Http -> setOf(URI(coordinates.url).host)
            is SinkCoordinates.Ntfy -> setOf(URI(coordinates.server).host)
        }
        val http = OkHttpTransport(HostAllowList(hosts), userAgent("Android"))
        val source = RemoteSnapshotDataSource(reader = object : SnapshotReader {
            override val id = when (coordinates) {
                is SinkCoordinates.Gist -> "gist"
                is SinkCoordinates.Http -> "http"
                is SinkCoordinates.Ntfy -> "ntfy"
            }

            override suspend fun read(previousEtag: String?): ReadResult {
                val token = vault.read(RemoteConfig.CREDENTIAL_ID)?.toProvider()?.refreshToken
                val reader = when (coordinates) {
                    is SinkCoordinates.Gist -> GistReader(http, coordinates.id, token)
                    is SinkCoordinates.Http -> HttpReader(http, coordinates.url, token)
                    is SinkCoordinates.Ntfy -> NtfyReader(http, coordinates.topic, coordinates.server, token)
                }
                return reader.read(previousEtag)
            }
        }, key = {
            vault.read(RemoteConfig.CREDENTIAL_ID)?.toProvider()?.accessToken?.takeIf { it.reveal().isNotBlank() }
        }, kid = prefs.remoteKid)
        remoteIdentity = identity
        return source.also { remoteSource = it }
    }
}
