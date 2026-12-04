package dev.daloni.aqw.providers.claude

import dev.daloni.aqw.model.AqwJson
import dev.daloni.aqw.provider.CredentialImporter
import dev.daloni.aqw.provider.ProviderCredentials
import dev.daloni.aqw.provider.Secret
import kotlin.time.Instant

object ClaudeImporters : CredentialImporter {
    override fun import(blob: String): ProviderCredentials? {
        val text = blob.trim()
        if (text.startsWith("sk-ant-oat01-") && text.none(Char::isWhitespace)) return ProviderCredentials(Secret(text))
        if (text.startsWith("sk-ant-ort01-") && text.none(Char::isWhitespace)) {
            return ProviderCredentials(Secret(""), Secret(text), Instant.fromEpochSeconds(0))
        }
        return runCatching {
            val dto = AqwJson.decodeFromString<CredentialsFileDto>(text).claudeAiOauth
                ?: AqwJson.decodeFromString<ClaudeCredentialsDto>(text)
            val access = dto.accessToken.orEmpty()
            val refresh = dto.refreshToken?.takeIf(String::isNotBlank)
            if (access.isBlank() && refresh == null) return null
            ProviderCredentials(Secret(access), refresh?.let(::Secret), dto.expiresAt?.let(Instant::fromEpochMilliseconds),
                buildMap {
                    dto.subscriptionType?.let { put("subscription_type", it) }
                    dto.rateLimitTier?.let { put("rate_limit_tier", it) }
                })
        }.getOrNull()
    }
}
