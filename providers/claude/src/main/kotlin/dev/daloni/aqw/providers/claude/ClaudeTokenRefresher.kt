package dev.daloni.aqw.providers.claude

import dev.daloni.aqw.model.AqwJson
import dev.daloni.aqw.provider.*
import kotlinx.serialization.SerializationException
import kotlin.time.Duration.Companion.seconds

internal class ClaudeTokenRefresher(private val clientId: String) {
    suspend fun refresh(
        ctx: ProviderContext,
        credentials: ProviderCredentials,
        check: (HttpResponse, Boolean) -> Unit,
    ): ProviderCredentials {
        require(ctx.credentials.ownership == CredentialOwnership.OWNED)
        val fields = mapOf(
            "grant_type" to "refresh_token",
            "refresh_token" to requireNotNull(credentials.refreshToken).reveal(),
            "client_id" to clientId,
        )
        var response = ctx.http.execute(ClaudeApi.token(fields))
        if (response.code in setOf(400, 415) && response.tokenError() != "invalid_grant") {
            response = ctx.http.execute(ClaudeApi.token(fields, asForm = true))
        }
        check(response, response.tokenError() == "invalid_grant")
        val dto = AqwJson.decodeFromString<TokenResponseDto>(response.bodyString())
        val access = dto.accessToken?.takeIf(String::isNotBlank) ?: throw SerializationException("Missing access token")
        return credentials.copy(
            accessToken = Secret(access),
            refreshToken = dto.refreshToken?.takeIf(String::isNotBlank)?.let(::Secret) ?: credentials.refreshToken,
            expiresAt = dto.expiresIn?.takeIf { it > 0 }?.let { ctx.clock.now() + it.seconds },
        )
    }
}

private fun HttpResponse.tokenError(): String? =
    runCatching { AqwJson.decodeFromString<TokenResponseDto>(bodyString()).error }.getOrNull()
