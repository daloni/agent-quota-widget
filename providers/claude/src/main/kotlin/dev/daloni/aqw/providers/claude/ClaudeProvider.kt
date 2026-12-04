package dev.daloni.aqw.providers.claude

import dev.daloni.aqw.model.*
import dev.daloni.aqw.provider.*
import kotlin.time.Instant

class ClaudeProvider(clientId: String = ClaudeApi.CLIENT_ID) : OAuthQuotaProvider() {
    override val id = AgentId.CLAUDE
    override val displayName = "Claude Code"
    override val credentialSpec = CredentialSpec(listOf(
        CredentialField("access_token", "Access token", secret = true, required = true),
        CredentialField("refresh_token", "Refresh token", secret = true, required = false),
    ), listOf(ClaudeImporters))
    private val refresher = ClaudeTokenRefresher(clientId)

    override fun usageRequest(credentials: ProviderCredentials) = ClaudeApi.usage(credentials)
    override fun parseUsage(response: HttpResponse, credentials: ProviderCredentials, now: Instant) =
        AqwJson.decodeFromString<ClaudeUsageDto>(response.bodyString()).toQuota(credentials.extras, now)

    override suspend fun refresh(ctx: ProviderContext, credentials: ProviderCredentials) =
        refresher.refresh(ctx, credentials, ::checkRefreshResponse)

    override fun missing(now: Instant) = authMissing(now, "no_claude_oauth")

    override fun usageFailure(response: HttpResponse, now: Instant): AgentQuota =
        if (response.code == 403 && response.bodyString().contains("user:profile")) {
            failure(now, QuotaStatus.AUTH_EXPIRED, "scope_missing", "The token lacks the user:profile scope.")
        } else {
            super.usageFailure(response, now)
        }
}
