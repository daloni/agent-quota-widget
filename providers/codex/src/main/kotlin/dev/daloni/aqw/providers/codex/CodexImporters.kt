package dev.daloni.aqw.providers.codex

import dev.daloni.aqw.model.AqwJson
import dev.daloni.aqw.provider.*
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

object CodexImporters : CredentialImporter {
    override fun import(blob: String): ProviderCredentials? = runCatching {
        val doc = AqwJson.decodeFromString<AuthJsonDto>(blob)
        if (doc.tokens == null && !doc.apiKey.isNullOrBlank()) {
            return ProviderCredentials(Secret(""), extras = mapOf("auth_mode" to "api_key"))
        }
        val tokens = doc.tokens ?: AqwJson.decodeFromString<RefreshResponseDto>(blob)
        tokens.credentials(lastRefresh = doc.lastRefresh)
    }.getOrNull()
}

internal fun RefreshResponseDto.credentials(
    previous: ProviderCredentials? = null,
    lastRefresh: String? = null,
): ProviderCredentials? {
    val access = accessToken?.takeIf(String::isNotBlank)?.let(::Secret) ?: previous?.accessToken
    val refresh = refreshToken?.takeIf(String::isNotBlank)?.let(::Secret) ?: previous?.refreshToken
    if (access == null && refresh == null) return null
    val claims = idToken?.let { Jwt.decodePayload(Secret(it))?.get("https://api.openai.com/auth") as? JsonObject }
    val account = accountId?.takeIf(String::isNotBlank) ?: claims.text("chatgpt_account_id")
    val expiry = if (!accessToken.isNullOrBlank()) access?.let(Jwt::expOf) else previous?.expiresAt
    return ProviderCredentials(access ?: Secret(""), refresh, expiry, buildMap {
        previous?.extras?.let(::putAll)
        account?.let { put("account_id", it) }
        claims.text("chatgpt_plan_type")?.let { put("plan", it) }
        lastRefresh?.let { put("last_refresh", it) }
    })
}

private fun JsonObject?.text(key: String) =
    (this?.get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf(String::isNotBlank)
