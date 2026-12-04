package dev.daloni.aqw.app

import dev.daloni.aqw.app.data.*
import dev.daloni.aqw.app.ui.agent.AgentSetupViewModel
import dev.daloni.aqw.app.work.refreshResult
import dev.daloni.aqw.datasource.remote.RemoteSnapshotException
import dev.daloni.aqw.model.*
import dev.daloni.aqw.provider.*
import androidx.work.ListenableWorker
import kotlin.test.*
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest

class QuotaRepositoryTest {
    private val now = Instant.parse("2026-12-04T18:00:00Z")
    private val clock = object : Clock { override fun now() = now }
    private val window = QuotaWindow("session", WindowKind.SESSION, "5h", 37.0)
    private val prior = AgentQuota(AgentId.CLAUDE, "Claude Code", status = QuotaStatus.OK, windows = listOf(window), fetchedAt = now)
    private val codex = AgentQuota(AgentId.CODEX, "Codex", status = QuotaStatus.OK, windows = listOf(window), fetchedAt = now)

    @Test
    fun combinesDirectAndRemoteAndPreservesPreviousWindows() = runTest {
        val store = MemoryStore(snapshot(prior))
        val limited = prior.copy(status = QuotaStatus.RATE_LIMITED, windows = emptyList(),
            error = QuotaError("rate_limited", "Back off", Instant.parse("2026-12-04T18:02:00Z")))
        val repository = repository(store, source { snapshot(limited) }, source { snapshot(codex) })
        assertTrue(repository.refresh())
        val result = store.snapshot.value?.agents.orEmpty()
        assertEquals(limited.copy(windows = prior.windows), result.first())
        assertEquals(codex, result.last())
    }

    @Test
    fun reportsRemoteVersionAndRetainsLastGoodBars() = runTest {
        val store = MemoryStore(snapshot(prior, codex))
        val repository = repository(store, source { snapshot(prior) }, source {
            throw RemoteSnapshotException("remote_version", "Update the app to read version 2.")
        })
        assertTrue(repository.refresh())
        val unavailable = store.snapshot.value?.agents?.last()
        assertEquals("remote_version", unavailable?.error?.code)
        assertEquals(codex.windows, unavailable?.windows)
    }

    @Test
    fun picksFreshestOkAndKeepsStaleStatusOnNextRefresh() {
        val old = prior.copy(fetchedAt = Instant.parse("2026-12-04T17:00:00Z"))
        val stale = prior.copy(status = QuotaStatus.STALE)
        assertEquals(prior, latestQuota(snapshot(old, prior, stale), prior.agentId))
        assertEquals(stale, mergeQuota(prior, stale))
        assertEquals(prior, mergeQuota(prior, old))
    }

    @Test
    fun refreshResultPreservesCancellationAndRetriesUnavailable() = runTest {
        assertEquals(ListenableWorker.Result.success(), refreshResult { true })
        assertEquals(ListenableWorker.Result.retry(), refreshResult { false })
        assertEquals(ListenableWorker.Result.retry(), refreshResult { error("Unavailable") })
        assertFailsWith<CancellationException> { refreshResult { throw CancellationException() } }
    }

    @Test
    fun agentSetupUsesFirstRecognizedImporter() {
        val credential = ProviderCredentials(Secret("FAKE"))
        val spec = CredentialSpec(listOf(CredentialField("access_token", "Access", true, true)),
            listOf(CredentialImporter { null }, CredentialImporter { credential }, CredentialImporter { error("Unexpected importer") }))
        val viewModel = AgentSetupViewModel(spec)
        assertSame(credential, viewModel.import("fixture"))
        assertNull(viewModel.fromFields(emptyMap()))
    }

    private fun repository(store: SnapshotStore, direct: QuotaDataSource, remote: QuotaDataSource) =
        QuotaRepository(store, { AppSettings(mapOf(AgentId.CLAUDE to AgentMode.DIRECT, AgentId.CODEX to AgentMode.REMOTE)) },
            ProviderRegistry(listOf(provider(AgentId.CLAUDE), provider(AgentId.CODEX))), direct, { remote }, clock)

    private fun source(fetch: suspend () -> QuotaSnapshot) = object : QuotaDataSource {
        override val id = "test"
        override suspend fun load() = fetch()
    }

    private fun provider(id: AgentId) = object : QuotaProvider {
        override val id = id
        override val displayName = id.value
        override val credentialSpec = CredentialSpec(emptyList())
        override suspend fun fetchQuota(ctx: ProviderContext) = error("Unexpected network")
    }

    private fun snapshot(vararg agents: AgentQuota) =
        QuotaSnapshot(generatedAt = now, source = SnapshotSource(SourceKind.DIRECT, "aqw-android/0.1.0"), agents = agents.toList())

    private class MemoryStore(initial: QuotaSnapshot?) : SnapshotStore {
        override val snapshot = MutableStateFlow(initial)
        override suspend fun write(snapshot: QuotaSnapshot?) { this.snapshot.value = snapshot }
    }
}
