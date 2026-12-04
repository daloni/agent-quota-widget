package dev.daloni.aqw.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Instant

import dev.daloni.aqw.model.serial.*

@Serializable(with = QuotaStatusSerializer::class)
enum class QuotaStatus {
    @SerialName("ok") OK,
    @SerialName("stale") STALE,                 // data older than staleness threshold (set by consumers, never by providers)
    @SerialName("auth_missing") AUTH_MISSING,   // no credentials configured
    @SerialName("auth_expired") AUTH_EXPIRED,   // 401 / invalid_grant / expired and not refreshable
    @SerialName("rate_limited") RATE_LIMITED,   // 429 from the usage endpoint
    @SerialName("error") ERROR,                 // network / 5xx / parse failure
    @SerialName("unknown") UNKNOWN,             // forward-compat for statuses added later
}
