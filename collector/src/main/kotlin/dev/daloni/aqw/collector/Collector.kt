package dev.daloni.aqw.collector

import dev.daloni.aqw.collector.config.CollectorConfig
import dev.daloni.aqw.collector.locators.CredentialLocator
import dev.daloni.aqw.collector.locators.LocatedCredentials
import dev.daloni.aqw.collector.secrets.*
import dev.daloni.aqw.model.*
import dev.daloni.aqw.provider.*
import dev.daloni.aqw.snapshot.*
import kotlinx.coroutines.*
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

internal class Collector(
    private val registry: ProviderRegistry,
    private val http: HttpTransport,
    private val secrets: SecretStore,
    private val locators: List<CredentialLocator>,
    private val clock: Clock = Clock.System,
) {
    fun locate(agentId: AgentId): LocatedCredentials? {
        val owned = secrets.getOwned(agentId.value)
        if (owned != null) return LocatedCredentials("owned", owned)
        var problem: LocatedCredentials? = null
        for (locator in locators.filter { it.agentId == agentId }) {
            val result = locator.locate() ?: continue
            if (result.credentials != null) return result
            problem = result
        }
        return problem
    }

    suspend fun collect(config: CollectorConfig, previous: QuotaSnapshot?): QuotaSnapshot = coroutineScope {
        val quotas = registry.all.filter { config.enabledAgents?.contains(it.id.value) != false }.map { provider ->
            async(Dispatchers.IO) {
                val now = clock.now()
                val old = previous?.agents?.find { it.agentId == provider.id }
                if (old != null && (old.error?.retryAfter?.let { it > now } == true ||
                        old.error?.code == "invalid_grant" || now - old.fetchedAt < 5.minutes)
                ) return@async old
                val quota = try {
                    val located = locate(provider.id)
                    if (located?.errorCode != null) {
                        provider.failure(now, QuotaStatus.AUTH_MISSING, located.errorCode, "Run doctor to grant Keychain access.")
                    } else {
                        withTimeoutOrNull(35_000) {
                            provider.fetchQuota(ProviderContext(http, handle(provider.id, located), clock, SilentLog))
                        } ?: provider.error(now, "timeout", "Quota request timed out.")
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    provider.error(now, "unavailable", "Could not read quota or credentials.")
                }
                if (quota.status == QuotaStatus.OK || old == null) quota
                else quota.copy(windows = old.windows, plan = old.plan, credits = old.credits)
            }
        }.awaitAll()
        QuotaSnapshot(generatedAt = clock.now(), source = SnapshotSource(
            SourceKind.COLLECTOR, "aqw-collector/0.1.0", config.hostLabel, config.intervalSeconds,
        ), agents = quotas)
    }

    fun handle(id: AgentId, located: LocatedCredentials?): CredentialHandle = object : CredentialHandle {
        override val ownership = if (located?.source == "owned") CredentialOwnership.OWNED else CredentialOwnership.BORROWED
        override suspend fun read() = located?.credentials

        override suspend fun update(credentials: ProviderCredentials) {
            check(ownership == CredentialOwnership.OWNED) { "Borrowed credentials are read-only" }
            secrets.putOwned(id.value, credentials)
        }
    }

    suspend fun publish(snapshot: QuotaSnapshot, sink: SnapshotSink, pairing: PairingUri?) {
        val plain = SnapshotCodec.encode(snapshot)
        val payload = pairing?.key?.let {
            SnapshotCodec.encode(SnapshotCrypto.encrypt(plain, SnapshotCrypto.decodeKey(it.reveal()), checkNotNull(pairing.kid)))
        } ?: plain
        sink.publish(payload, "application/json")
    }

    private object SilentLog : SafeLogger {
        override fun debug(msg: String) = Unit
        override fun warn(msg: String, t: Throwable?) = Unit
    }
}
