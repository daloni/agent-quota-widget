package dev.daloni.aqw.providers.codex

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
internal data class RateLimitStatusPayloadDto(
    @SerialName("plan_type") val planType: String? = null,
    @SerialName("rate_limit") val rateLimit: RateLimitDetailsDto? = null,
    val credits: CreditsDto? = null,
    @SerialName("additional_rate_limits") val additional: List<AdditionalRateLimitDto?>? = null,
    @SerialName("rate_limit_reached_type") val reachedType: ReachedTypeDto? = null,
)

@Serializable
internal data class RateLimitDetailsDto(
    val allowed: Boolean? = null,
    @SerialName("limit_reached") val limitReached: Boolean? = null,
    @SerialName("primary_window") val primary: WindowSnapshotDto? = null,
    @SerialName("secondary_window") val secondary: WindowSnapshotDto? = null,
)

@Serializable
internal data class WindowSnapshotDto(
    @SerialName("used_percent") val usedPercent: Double? = null,
    @SerialName("limit_window_seconds") val limitWindowSeconds: Long? = null,
    @SerialName("reset_after_seconds") val resetAfterSeconds: Long? = null,
    @SerialName("reset_at") val resetAt: Long? = null,
)

@Serializable
internal data class AdditionalRateLimitDto(
    @SerialName("limit_name") val limitName: String? = null,
    @SerialName("metered_feature") val meteredFeature: String? = null,
    @SerialName("rate_limit") val rateLimit: RateLimitDetailsDto? = null,
)

@Serializable
internal data class CreditsDto(
    @SerialName("has_credits") val hasCredits: Boolean? = null,
    val unlimited: Boolean? = null,
    val balance: JsonElement? = null,
)

@Serializable
internal data class ReachedTypeDto(val type: String? = null)

@Serializable
internal class AuthJsonDto(
    @SerialName("OPENAI_API_KEY") val apiKey: String? = null,
    val tokens: RefreshResponseDto? = null,
    @SerialName("last_refresh") val lastRefresh: String? = null,
)

@Serializable
internal class RefreshResponseDto(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("id_token") val idToken: String? = null,
    @SerialName("account_id") val accountId: String? = null,
)
