package dev.daloni.aqw.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Instant

import dev.daloni.aqw.model.serial.*

@Serializable
data class AgentQuota(
    @SerialName("agent_id") val agentId: AgentId,
    @SerialName("display_name") val displayName: String,
    val plan: String? = null,                         // "max_20x", "pro", "plus", ... (provider-specific, lowercase)
    val account: AccountLabel? = null,
    val status: QuotaStatus,
    val windows: List<QuotaWindow> = emptyList(),
    val credits: Credits? = null,
    @SerialName("fetched_at") @Serializable(InstantIso::class) val fetchedAt: Instant,
    val error: QuotaError? = null,
)

/** Never an email by default: a user-chosen label or a short hash. */
@Serializable
data class AccountLabel(val label: String)

@Serializable
data class Credits(
    val unlimited: Boolean? = null,
    val balance: Double? = null,
    val currency: String? = null,             // "USD" or null when the unit is "credits"
    @SerialName("used") val used: Double? = null,
    @SerialName("limit") val limit: Double? = null,
)

@Serializable
data class QuotaError(
    val code: String,                           // machine code: "http_401", "invalid_grant", "parse", "network", "scope_missing", ...
    val message: String,                        // human, already redacted, no tokens
    @SerialName("retry_after") @Serializable(InstantIso::class) val retryAfter: Instant? = null,
)
