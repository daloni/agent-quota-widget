package dev.daloni.aqw.providers.claude

import dev.daloni.aqw.model.AqwJson
import dev.daloni.aqw.provider.HttpTransport
import dev.daloni.aqw.provider.ProviderCredentials
import dev.daloni.aqw.provider.Secret
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

class ClaudePkceLogin(
    private val transport: HttpTransport,
    private val clock: Clock = Clock.System,
    private val clientId: String = ClaudeApi.CLIENT_ID,
) {
    class Session internal constructor(internal val verifier: String, internal val state: String, val authorizeUrl: String)

    fun begin(): Session {
        val verifier = random()
        val state = random()
        return Session(verifier, state, buildAuthorizeUrl(verifier, state))
    }

    fun buildAuthorizeUrl(verifier: String, state: String): String {
        val challenge = encode(MessageDigest.getInstance("SHA-256").digest(verifier.encodeToByteArray()))
        return ClaudeApi.AUTHORIZE_URL + "?" + ClaudeApi.query(mapOf(
            "code" to "true", "client_id" to clientId, "response_type" to "code",
            "redirect_uri" to ClaudeApi.REDIRECT_URI, "scope" to ClaudeApi.SCOPES,
            "code_challenge" to challenge, "code_challenge_method" to "S256", "state" to state,
        ))
    }

    suspend fun exchange(session: Session, codeWithState: String): ProviderCredentials {
        val parts = codeWithState.trim().split('#')
        require(parts.size == 2 && parts[0].isNotBlank() && parts[1] == session.state) { "Invalid sign-in code or state" }
        val response = transport.execute(ClaudeApi.token(mapOf(
            "grant_type" to "authorization_code", "code" to parts[0], "redirect_uri" to ClaudeApi.REDIRECT_URI,
            "client_id" to clientId, "code_verifier" to session.verifier, "state" to session.state,
        )))
        if (response.code !in 200..299) throw IOException("Sign-in failed")
        val dto = runCatching { AqwJson.decodeFromString<TokenResponseDto>(response.bodyString()) }
            .getOrElse { throw IOException("Invalid sign-in response") }
        val access = dto.accessToken?.takeIf(String::isNotBlank) ?: throw IOException("Invalid sign-in response")
        if (dto.scope?.split(' ')?.contains("user:profile") == false) throw IOException("Sign-in lacks usage scope")
        return ProviderCredentials(
            Secret(access), dto.refreshToken?.takeIf(String::isNotBlank)?.let(::Secret),
            dto.expiresIn?.takeIf { it > 0 }?.let { clock.now() + it.seconds },
        )
    }

    private fun random() = encode(ByteArray(32).also(SecureRandom()::nextBytes))
    private fun encode(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}
