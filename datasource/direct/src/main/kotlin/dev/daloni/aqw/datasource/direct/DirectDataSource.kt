package dev.daloni.aqw.datasource.direct

import dev.daloni.aqw.model.*
import dev.daloni.aqw.provider.*
import kotlinx.coroutines.*
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

class DirectDataSource(
    private val registry: ProviderRegistry,
    private val vault: CredentialVault,
    private val http: HttpTransport,
    private val clock: Clock = Clock.System,
    private val enabled: suspend () -> Set<AgentId> = { vault.list() },
    private val previous: suspend () -> QuotaSnapshot? = { null },
) : QuotaDataSource {
    override val id = "direct"

    override suspend fun load(): QuotaSnapshot = coroutineScope {
        val selected = enabled()
        val oldQuotas = previous()?.agents.orEmpty().associateBy { it.agentId }
        val quotas = registry.all.filter { it.id in selected }.map { provider ->
            async {
                val now = clock.now()
                val old = oldQuotas[provider.id]
                if (old?.error?.retryAfter?.let { it > now } == true) return@async old
                if (old != null && (old.error?.code == "invalid_grant" || now - old.fetchedAt < 5.minutes)) {
                    return@async old
                }
                try {
                    val stored = vault.read(provider.id)
                    withTimeoutOrNull(30_000) {
                        provider.fetchQuota(ProviderContext(http, VaultCredentialHandle(vault, provider.id, stored), clock, SilentLog))
                    } ?: provider.error(now, "timeout", "Quota request timed out.")
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: CredentialsLostException) {
                    provider.failure(now, QuotaStatus.AUTH_MISSING, "credentials_lost", "Saved credentials were lost. Please add them again.")
                } catch (_: Exception) {
                    provider.error(now, "unavailable", "Could not read quota or credentials.")
                }
            }
        }.awaitAll()
        QuotaSnapshot(generatedAt = clock.now(), source = SnapshotSource(
            SourceKind.DIRECT, "aqw-android/0.1.0", intervalSeconds = 900,
        ), agents = quotas)
    }

    private object SilentLog : SafeLogger {
        override fun debug(msg: String) = Unit
        override fun warn(msg: String, t: Throwable?) = Unit
    }
}
