package dev.daloni.aqw.app.data

import dev.daloni.aqw.datasource.remote.RemoteSnapshotException
import dev.daloni.aqw.model.*
import dev.daloni.aqw.provider.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

internal class QuotaRepository(
    private val store: SnapshotStore,
    private val getSettings: suspend () -> AppSettings,
    private val registry: ProviderRegistry,
    private val direct: QuotaDataSource,
    private val remote: (AppSettings) -> QuotaDataSource?,
    private val clock: Clock = Clock.System,
) {
    val snapshot = store.snapshot

    suspend fun refresh(): Boolean = coroutineScope {
        val settings = getSettings()
        val saved = snapshot.first()
        val previous = saved?.agents.orEmpty().associateBy { it.agentId }
        val directLoad = async { if (settings.modes.containsValue(AgentMode.DIRECT)) direct.load() else null }
        val remoteLoad = async {
            if (!settings.modes.containsValue(AgentMode.REMOTE)) return@async RemoteLoad()
            try {
                val source = remote(settings) ?: throw RemoteSnapshotException("remote_unconfigured", "Pair with the collector first.")
                RemoteLoad(source.load())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: RemoteSnapshotException) {
                RemoteLoad(error = QuotaError(failure.code, failure.message.orEmpty()))
            } catch (_: Exception) {
                RemoteLoad(error = QuotaError("remote_unavailable", "Could not read the collector snapshot."))
            }
        }
        val directSnapshot = directLoad.await()
        val remoteResult = remoteLoad.await()
        val now = clock.now()
        val quotas = registry.all.mapNotNull { provider ->
            val old = previous[provider.id]
            val next = when (settings.mode(provider.id)) {
                AgentMode.OFF -> return@mapNotNull null
                AgentMode.DIRECT -> latestQuota(directSnapshot, provider.id) ?: provider.authMissing(now)
                AgentMode.REMOTE -> latestQuota(remoteResult.snapshot, provider.id)
                    ?: remoteResult.error?.let { provider.error(now, it.code, it.message) }
                    ?: provider.authMissing(now, "remote_agent_missing")
            }
            val merged = mergeQuota(old, next)
            if (settings.mode(provider.id) == AgentMode.DIRECT &&
                merged.status == QuotaStatus.OK && now - merged.fetchedAt > 45.minutes
            ) merged.copy(status = QuotaStatus.STALE) else merged
        }
        val remoteSource = remoteResult.snapshot?.source
        val onlyRemote = settings.modes.containsValue(AgentMode.REMOTE) && !settings.modes.containsValue(AgentMode.DIRECT)
        val mixedSource = SnapshotSource(SourceKind.DIRECT, "aqw-android/0.1.0",
            intervalSeconds = maxOf(900L, remoteSource?.intervalSeconds ?: 900L))
        val generatedAt = if (onlyRemote) remoteResult.snapshot?.generatedAt ?: saved?.generatedAt ?: now else now
        store.write(QuotaSnapshot(generatedAt = generatedAt,
            source = if (onlyRemote) remoteSource ?: saved?.source ?: mixedSource else mixedSource, agents = quotas))
        remoteResult.error?.code != "remote_unavailable"
    }

    suspend fun remove(ids: Set<AgentId>) {
        val old = snapshot.first() ?: return
        store.write(old.copy(agents = old.agents.filterNot { it.agentId in ids }))
    }

    suspend fun clear() = store.write(null)

    private data class RemoteLoad(val snapshot: QuotaSnapshot? = null, val error: QuotaError? = null)
}

internal fun latestQuota(snapshot: QuotaSnapshot?, id: AgentId): AgentQuota? {
    val entries = snapshot?.agents.orEmpty().filter { it.agentId == id }
    return entries.filter { it.status == QuotaStatus.OK }.maxByOrNull { it.fetchedAt }
        ?: entries.maxByOrNull { it.fetchedAt }
}

internal fun mergeQuota(previous: AgentQuota?, next: AgentQuota): AgentQuota {
    if (previous == null) return next
    if (next.status == QuotaStatus.OK) {
        return if (previous.status == QuotaStatus.OK && previous.fetchedAt > next.fetchedAt) previous else next
    }
    return if (next.windows.isNotEmpty()) next else next.copy(
        windows = previous.windows, plan = next.plan ?: previous.plan, credits = next.credits ?: previous.credits,
    )
}
