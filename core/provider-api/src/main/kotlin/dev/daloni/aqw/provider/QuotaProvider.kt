package dev.daloni.aqw.provider

import dev.daloni.aqw.model.*
import kotlin.time.Clock
import kotlin.time.Instant

/** Everything a provider may touch. Providers do no other I/O. */
class ProviderContext(
    val http: HttpTransport,
    val credentials: CredentialHandle,
    val clock: Clock = Clock.System,
    val log: SafeLogger,
)

interface SafeLogger {           // implementations must run messages through Redactor
    fun debug(msg: String)
    fun warn(msg: String, t: Throwable? = null)
}

interface QuotaProvider {
    val id: AgentId
    val displayName: String
    val credentialSpec: CredentialSpec

    /**
     * Fetch current quota. MUST NOT throw for expected failures: map them to an AgentQuota
     * with status AUTH_MISSING / AUTH_EXPIRED / RATE_LIMITED / ERROR. May throw only
     * CancellationException.
     * Refresh tokens only if ctx.credentials.ownership == OWNED.
     */
    suspend fun fetchQuota(ctx: ProviderContext): AgentQuota
}

class ProviderRegistry(providers: List<QuotaProvider>) {
    private val byId = providers.associateBy { it.id }
    init { require(byId.size == providers.size) { "duplicate provider id" } }
    val all: List<QuotaProvider> get() = byId.values.toList()
    operator fun get(id: AgentId): QuotaProvider? = byId[id]
}
