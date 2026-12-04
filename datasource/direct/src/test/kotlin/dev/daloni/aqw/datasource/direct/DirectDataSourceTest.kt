package dev.daloni.aqw.datasource.direct

import dev.daloni.aqw.model.*
import dev.daloni.aqw.provider.*
import kotlin.test.*
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest

class DirectDataSourceTest {
    private val now = Instant.parse("2026-12-04T18:00:00Z")
    private val clock = object : Clock { override fun now() = now }
    private val vault = MemoryVault()
    private val http = HttpTransport { error("Unexpected network I/O") }

    @Test
    fun borrowedHandleCannotUpdateVault() = runTest {
        val original = StoredCredential(CredentialOwnership.BORROWED, "FAKE-old")
        vault.write(AgentId.CLAUDE, original)
        val handle = VaultCredentialHandle(vault, AgentId.CLAUDE, original)
        assertFailsWith<IllegalStateException> {
            handle.update(ProviderCredentials(Secret("FAKE-new")))
        }
        assertSame(original, vault.read(AgentId.CLAUDE))
    }

    @Test
    fun ownedHandlePersistsRotation() = runTest {
        val original = StoredCredential(CredentialOwnership.OWNED, "FAKE-old")
        vault.write(AgentId.CLAUDE, original)
        val handle = VaultCredentialHandle(vault, AgentId.CLAUDE, original)
        val renewed = ProviderCredentials(Secret("FAKE-new"))
        handle.update(renewed)
        assertTrue(vault.read(AgentId.CLAUDE)?.toProvider() == renewed)
    }

    @Test
    fun skipsBlockedAndTimesOutSlowAgent() = runTest {
        var requested = false
        val registry = ProviderRegistry(listOf(
            provider(AgentId.CLAUDE) { requested = true; error("blocked provider ran") },
            provider(AgentId.CODEX) { delay(31_000); error("slow provider completed") },
        ))
        val limited = AgentQuota(AgentId.CLAUDE, "Claude", status = QuotaStatus.RATE_LIMITED,
            fetchedAt = now, error = QuotaError("rate_limited", "Back off", Instant.parse("2026-12-04T18:02:00Z")))
        val old = QuotaSnapshot(generatedAt = now, source = SnapshotSource(SourceKind.DIRECT, "aqw-android/0.1.0"),
            agents = listOf(limited))
        val quota = DirectDataSource(registry, vault, http, clock, enabled = { setOf(AgentId.CLAUDE, AgentId.CODEX) },
            previous = { old }).load()
        assertFalse(requested)
        assertEquals(limited, quota.agents.first())
        assertEquals("timeout", quota.agents.last().error?.code)
    }

    private fun provider(id: AgentId, fetch: suspend () -> AgentQuota) = object : QuotaProvider {
        override val id = id
        override val displayName = id.value
        override val credentialSpec = CredentialSpec(emptyList())
        override suspend fun fetchQuota(ctx: ProviderContext) = fetch()
    }
    private class MemoryVault : CredentialVault {
        private val data = mutableMapOf<AgentId, StoredCredential>()
        override suspend fun read(agentId: AgentId) = data[agentId]
        override suspend fun write(agentId: AgentId, value: StoredCredential) { data[agentId] = value }
        override suspend fun delete(agentId: AgentId) { data.remove(agentId) }
        override suspend fun list() = data.keys.toSet()
        override suspend fun clear() { data.clear() }
    }
}
