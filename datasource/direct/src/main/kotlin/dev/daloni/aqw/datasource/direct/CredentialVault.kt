package dev.daloni.aqw.datasource.direct

import dev.daloni.aqw.model.AgentId

interface CredentialVault {
    suspend fun read(agentId: AgentId): StoredCredential?
    suspend fun write(agentId: AgentId, value: StoredCredential)
    suspend fun delete(agentId: AgentId)
    suspend fun list(): Set<AgentId>
    suspend fun clear()
}

class CredentialsLostException : IllegalStateException("Saved credentials were lost. Please add them again.")
