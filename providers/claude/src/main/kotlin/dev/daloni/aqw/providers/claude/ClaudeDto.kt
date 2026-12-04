package dev.daloni.aqw.providers.claude

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
internal data class ClaudeUsageDto(
    @SerialName("five_hour") val fiveHour: WindowDto? = null,
    @SerialName("seven_day") val sevenDay: WindowDto? = null,
    @SerialName("seven_day_oauth_apps") val sevenDayOauthApps: WindowDto? = null,
    @SerialName("seven_day_opus") val sevenDayOpus: WindowDto? = null,
    @SerialName("seven_day_sonnet") val sevenDaySonnet: WindowDto? = null,
    @SerialName("extra_usage") val extraUsage: ExtraUsageDto? = null,
    val limits: List<JsonElement>? = null,
)

@Serializable
internal data class WindowDto(
    val utilization: JsonElement? = null,
    @SerialName("resets_at") val resetsAt: String? = null,
)

@Serializable
internal data class ExtraUsageDto(
    @SerialName("is_enabled") val enabled: Boolean? = null,
    @SerialName("monthly_limit") val limit: Double? = null,
    @SerialName("used_credits") val used: Double? = null,
    val currency: String? = null,
)

@Serializable
internal class TokenResponseDto(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("expires_in") val expiresIn: Long? = null,
    val scope: String? = null,
    val error: String? = null,
)

@Serializable
internal class CredentialsFileDto(val claudeAiOauth: ClaudeCredentialsDto? = null)

@Serializable
internal class ClaudeCredentialsDto(
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val expiresAt: Long? = null,
    val subscriptionType: String? = null,
    val rateLimitTier: String? = null,
)
