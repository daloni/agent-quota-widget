package dev.daloni.aqw.providers.codex

import dev.daloni.aqw.model.AqwJson
import dev.daloni.aqw.provider.*

internal class CodexTokenRefresher(private val clientId: String) {
    suspend fun refresh(ctx: ProviderContext, old: ProviderCredentials, check: (HttpResponse, Boolean) -> Unit):
        ProviderCredentials {
        require(ctx.credentials.ownership == CredentialOwnership.OWNED)
        val response = ctx.http.execute(CodexApi.refresh(requireNotNull(old.refreshToken), clientId))
        val body = response.bodyString()
        val invalid = response.code == 400 && listOf(
            "invalid_grant", "refresh token has expired", "was already used", "was revoked",
            "refresh_token_reused", "refresh_token_expired", "refresh_token_invalidated",
        ).any { body.contains(it, ignoreCase = true) }
        check(response, invalid)
        return AqwJson.decodeFromString<RefreshResponseDto>(body).credentials(old, ctx.clock.now().toString()) ?: old
    }
}
