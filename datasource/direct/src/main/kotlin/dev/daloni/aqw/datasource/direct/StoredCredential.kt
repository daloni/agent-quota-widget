package dev.daloni.aqw.datasource.direct

import dev.daloni.aqw.provider.CredentialOwnership
import dev.daloni.aqw.provider.ProviderCredentials
import dev.daloni.aqw.provider.Secret
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
class StoredCredential(
    val ownership: CredentialOwnership,
    private val accessToken: String,
    private val refreshToken: String? = null,
    private val expiresAtEpochMs: Long? = null,
    private val extras: Map<String, String> = emptyMap(),
) {
    fun toProvider() = ProviderCredentials(Secret(accessToken), refreshToken?.let(::Secret),
        expiresAtEpochMs?.let(Instant::fromEpochMilliseconds), extras)

    companion object {
        fun from(ownership: CredentialOwnership, credentials: ProviderCredentials) = StoredCredential(
            ownership, credentials.accessToken.reveal(), credentials.refreshToken?.reveal(),
            credentials.expiresAt?.toEpochMilliseconds(), credentials.extras,
        )
    }
}
