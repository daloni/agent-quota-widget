package dev.daloni.aqw.providers.claude

import dev.daloni.aqw.provider.HttpRequest
import dev.daloni.aqw.provider.ProviderCredentials
import java.net.URLEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

object ClaudeApi {
    const val USAGE_URL = "https://api.anthropic.com/api/oauth/usage"
    const val BETA = "oauth-2025-04-20"
    const val TOKEN_URL = "https://platform.claude.com/v1/oauth/token"
    const val LEGACY_TOKEN_URL = "https://console.anthropic.com/v1/oauth/token"
    const val CLIENT_ID = "9d1c250a-e61b-44d9-88ed-5944d1962f5e"
    const val AUTHORIZE_URL = "https://claude.com/cai/oauth/authorize"
    const val REDIRECT_URI = "https://platform.claude.com/oauth/code/callback"
    const val SCOPES = "user:profile user:inference"

    internal fun usage(credentials: ProviderCredentials) = HttpRequest(
        "GET", USAGE_URL, mapOf(
            "Authorization" to "Bearer ${credentials.accessToken.reveal()}",
            "anthropic-beta" to BETA,
            "Accept" to "application/json",
        )
    )

    internal fun token(fields: Map<String, String>, asForm: Boolean = false): HttpRequest =
        HttpRequest(
            "POST", TOKEN_URL, mapOf("Accept" to "application/json"),
            (if (asForm) query(fields) else JsonObject(fields.mapValues { JsonPrimitive(it.value) }).toString())
                .encodeToByteArray(),
            if (asForm) "application/x-www-form-urlencoded" else "application/json",
        )

    internal fun query(values: Map<String, String>) = values.entries.joinToString("&") { (key, value) ->
        "${encode(key)}=${encode(value)}"
    }

    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
