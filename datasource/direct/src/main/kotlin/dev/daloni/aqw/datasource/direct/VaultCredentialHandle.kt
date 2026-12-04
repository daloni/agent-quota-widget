package dev.daloni.aqw.datasource.direct

import dev.daloni.aqw.model.AgentId
import dev.daloni.aqw.provider.*

class VaultCredentialHandle(
    private val vault: CredentialVault,
    private val id: AgentId,
    private val stored: StoredCredential?,
) : CredentialHandle {
    override val ownership = stored?.ownership ?: CredentialOwnership.BORROWED

    override suspend fun read(): ProviderCredentials? = stored?.toProvider()

    override suspend fun update(credentials: ProviderCredentials) {
        check(ownership == CredentialOwnership.OWNED) { "Borrowed credentials are read-only" }
        vault.write(id, StoredCredential.from(ownership, credentials))
    }
}
