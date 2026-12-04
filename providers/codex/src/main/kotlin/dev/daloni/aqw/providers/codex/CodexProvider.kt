package dev.daloni.aqw.providers.codex

import dev.daloni.aqw.model.*
import dev.daloni.aqw.provider.*
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

class CodexProvider(clientId: String = CodexApi.CLIENT_ID) : OAuthQuotaProvider() {
    override val id = AgentId.CODEX
    override val displayName = "Codex"
    override val credentialSpec = CredentialSpec(listOf(
        CredentialField("access_token", "Access token", secret = true, required = true),
        CredentialField("refresh_token", "Refresh token", secret = true, required = false),
        CredentialField("account_id", "ChatGPT account ID", secret = false, required = false),
    ), listOf(CodexImporters))
    private val refresher = CodexTokenRefresher(clientId)

    override fun usageRequest(credentials: ProviderCredentials) = CodexApi.usage(credentials)
    override fun parseUsage(response: HttpResponse, credentials: ProviderCredentials, now: Instant) =
        AqwJson.decodeFromString<RateLimitStatusPayloadDto>(response.bodyString()).toQuota(credentials.extras, now)

    override fun needsRefresh(credentials: ProviderCredentials, now: Instant): Boolean =
        super.needsRefresh(credentials, now) || credentials.extras["last_refresh"]
            ?.let { runCatching { Instant.parse(it) }.getOrNull() }
            ?.let { it < now - 8.days } == true

    override suspend fun refresh(ctx: ProviderContext, credentials: ProviderCredentials) =
        refresher.refresh(ctx, credentials, ::checkRefreshResponse)
}
