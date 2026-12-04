package dev.daloni.aqw.providers.codex

import dev.daloni.aqw.provider.HttpRequest
import dev.daloni.aqw.provider.ProviderCredentials
import dev.daloni.aqw.provider.Secret
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object CodexApi {
    const val USAGE_URL = "https://chatgpt.com/backend-api/wham/usage"
    const val TOKEN_URL = "https://auth.openai.com/oauth/token"
    const val CLIENT_ID = "app_EMoamEEZ73f0CkXaXp7hrann"
    const val USER_AGENT = "codex-cli"
    const val HEADER_ACCOUNT = "ChatGPT-Account-Id"

    internal fun usage(credentials: ProviderCredentials) = HttpRequest(
        "GET", USAGE_URL, buildMap {
            put("Authorization", "Bearer ${credentials.accessToken.reveal()}")
            put("Accept", "application/json")
            put("User-Agent", USER_AGENT)
            credentials.extras["account_id"]?.takeIf(String::isNotBlank)?.let { put(HEADER_ACCOUNT, it) }
        }
    )

    internal fun refresh(token: Secret, clientId: String): HttpRequest {
        val body = buildJsonObject {
            put("grant_type", "refresh_token")
            put("client_id", clientId)
            put("refresh_token", token.reveal())
        }
        return HttpRequest("POST", TOKEN_URL, mapOf("Accept" to "application/json"),
            body.toString().encodeToByteArray(), "application/json")
    }
}
