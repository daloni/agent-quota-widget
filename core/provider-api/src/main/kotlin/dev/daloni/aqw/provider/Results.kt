package dev.daloni.aqw.provider

import dev.daloni.aqw.model.AgentQuota
import dev.daloni.aqw.model.QuotaError
import dev.daloni.aqw.model.QuotaStatus
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

fun QuotaProvider.failure(
    now: Instant,
    status: QuotaStatus,
    code: String,
    message: String,
    retryAfter: Instant? = null,
): AgentQuota = AgentQuota(
    agentId = id,
    displayName = displayName,
    status = status,
    fetchedAt = now,
    error = QuotaError(code, Redactor.redact(message), retryAfter),
)

fun QuotaProvider.authMissing(now: Instant, code: String = "auth_missing"): AgentQuota =
    failure(now, QuotaStatus.AUTH_MISSING, code, "Add credentials to view quota.")

fun QuotaProvider.error(now: Instant, code: String, message: String): AgentQuota =
    failure(now, QuotaStatus.ERROR, code, message)

fun QuotaProvider.rateLimited(now: Instant, response: HttpResponse): AgentQuota =
    failure(now, QuotaStatus.RATE_LIMITED, "rate_limited", "Quota endpoint rate limited.",
        RetryAfter.parse(response.header("Retry-After"), now) ?: (now + 15.minutes))
