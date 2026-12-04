package dev.daloni.aqw.provider

import dev.daloni.aqw.model.*
import kotlin.time.Clock
import kotlin.time.Instant

/** Who may rotate the credential. Refresh-token rotation invalidates the previous refresh token. */
enum class CredentialOwnership {
    /** Obtained by this app/collector itself (own OAuth login or explicitly handed over). May refresh & persist. */
    OWNED,
    /** Read from another tool's store (Claude Code Keychain, ~/.codex/auth.json). Read-only: NEVER refresh. */
    BORROWED,
}

data class ProviderCredentials(
    val accessToken: Secret,
    val refreshToken: Secret? = null,
    val expiresAt: Instant? = null,
    /** Provider-specific non-secret extras, e.g. "account_id" (Codex), "subscription_type" (Claude). */
    val extras: Map<String, String> = emptyMap(),
)

interface CredentialHandle {
    val ownership: CredentialOwnership
    suspend fun read(): ProviderCredentials?
    /** Persist refreshed credentials. Throws IllegalStateException when ownership == BORROWED. */
    suspend fun update(credentials: ProviderCredentials)
}

class InMemoryCredentialHandle(
    override val ownership: CredentialOwnership,
    initial: ProviderCredentials? = null,
) : CredentialHandle {
    private val current = java.util.concurrent.atomic.AtomicReference(initial)
    override suspend fun read(): ProviderCredentials? = current.get()
    override suspend fun update(credentials: ProviderCredentials) {
        check(ownership == CredentialOwnership.OWNED) { "Borrowed credentials are read-only" }
        current.set(credentials)
    }
}
