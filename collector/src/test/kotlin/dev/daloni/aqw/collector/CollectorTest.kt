package dev.daloni.aqw.collector

import dev.daloni.aqw.collector.config.*
import dev.daloni.aqw.collector.locators.*
import dev.daloni.aqw.collector.secrets.*
import dev.daloni.aqw.model.*
import dev.daloni.aqw.provider.*
import dev.daloni.aqw.providers.codex.CodexImporters
import dev.daloni.aqw.snapshot.*
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.*
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest

class CollectorTest {
    @get:Rule val folder = TemporaryFolder()
    private val now = Instant.parse("2026-12-04T18:00:00Z")
    private val clock = object : Clock { override fun now() = now }
    private val sinklessHttp = HttpTransport { error("Unexpected network request") }
    private val window = QuotaWindow("session", WindowKind.SESSION, "5h", 37.0)
    private val credentials = ProviderCredentials(Secret("FAKE-access"))

    @Test
    fun carriesWindowsForwardAndKeepsOtherAgents() = runTest {
        val old = AgentQuota(AgentId.CLAUDE, "Claude", status = QuotaStatus.OK, windows = listOf(window),
            fetchedAt = Instant.parse("2026-12-04T17:50:00Z"))
        val collector = Collector(ProviderRegistry(listOf(
            provider(AgentId.CLAUDE) { throw IllegalStateException() },
            provider(AgentId.CODEX) {
                assertEquals(CredentialOwnership.BORROWED, it.credentials.ownership)
                assertFailsWith<IllegalStateException> { it.credentials.update(credentials) }
                assertTrue(it.credentials.read() == credentials)
                AgentQuota(AgentId.CODEX, "Codex", status = QuotaStatus.OK, windows = listOf(window), fetchedAt = now)
            },
        )), sinklessHttp, store(), listOf(locator(AgentId.CODEX)), clock)
        val snapshot = collector.collect(CollectorConfig(), QuotaSnapshot(generatedAt = now,
            source = SnapshotSource(SourceKind.COLLECTOR, "aqw-collector/0.1.0"), agents = listOf(old)))
        assertEquals(2, snapshot.agents.size)
        val claude = snapshot.agents.first()
        assertEquals(QuotaStatus.ERROR, claude.status)
        assertEquals(listOf(window), claude.windows)
        assertEquals(QuotaStatus.OK, snapshot.agents.last().status)
        val sink = MemorySink()
        val key = SnapshotCrypto.newKey()
        val pairing = PairingUri(SinkCoordinates.Gist("abc"), Secret(SnapshotCrypto.encodeKey(key)), "k1")
        collector.publish(snapshot, sink, pairing)
        val envelope = assertIs<DecodeResult.Envelope>(SnapshotCodec.decode(sink.payload)).envelope
        val plain = SnapshotCrypto.decrypt(envelope, key)
        assertEquals(snapshot, assertIs<DecodeResult.Plain>(SnapshotCodec.decode(plain)).snapshot)
        assertFalse(plain.decodeToString().contains("FAKE"))
    }

    @Test
    fun shortCadenceAndInvalidGrantSkipProvider() = runTest {
        val previous = listOf(
            AgentQuota(AgentId.CLAUDE, "Claude", status = QuotaStatus.AUTH_EXPIRED,
                error = QuotaError("invalid_grant", "Sign in again."), fetchedAt = Instant.parse("2026-12-04T17:00:00Z")),
            AgentQuota(AgentId.CODEX, "Codex", status = QuotaStatus.OK, windows = listOf(window), fetchedAt = now),
        )
        val registry = ProviderRegistry(previous.map { quota -> provider(quota.agentId) { error("Unexpected fetch") } })
        val collector = Collector(registry, sinklessHttp, store(), emptyList(), clock)
        val snapshot = QuotaSnapshot(generatedAt = now,
            source = SnapshotSource(SourceKind.COLLECTOR, "aqw-collector/0.1.0"), agents = previous)
        assertEquals(previous, collector.collect(CollectorConfig(), snapshot).agents)
    }

    @Test
    fun gistSinkRefusesToPublishUnencrypted() {
        val path = folder.root.toPath()
        val config = ConfigStore(path)
        config.write(CollectorConfig(sink = "gist", gistId = "abc"))
        val runtime = CollectorRuntime(home = path, config = config, secrets = store(), providerTransport = sinklessHttp)
        val error = assertFailsWith<com.github.ajalt.clikt.core.CliktError> { runtime.once(dryRun = false, print = false) {} }
        assertTrue(error.message.orEmpty().contains("pair"))
    }

    @Test
    fun configUsesPrivatePermissionsAndPairingPersists() {
        val path = folder.root.toPath()
        val config = ConfigStore(path)
        config.write(CollectorConfig(sink = "gist", gistId = "abc"))
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(path.resolve("config.json"))))
        val runtime = CollectorRuntime(home = path, config = config, secrets = store(), providerTransport = sinklessHttp)
        val original = runtime.pairing(false)
        assertTrue(original.format() == runtime.pairing(false).format())
        assertTrue(original.format() != runtime.pairing(true).format())
    }

    @Test
    fun parsesSyntheticFilesAndKeychainFailure() {
        val file = folder.root.toPath().resolve("auth.json")
        Files.writeString(file, """{"tokens":{"access_token":"FAKE-access"}}""")
        val result = FileCredentialLocator(AgentId.CODEX, file, CodexImporters).locate()
        assertTrue(result?.credentials == credentials)
        val locator = ClaudeKeychainLocator { args ->
            assertEquals(listOf("/usr/bin/security", "find-generic-password", "-s", "Claude Code-credentials", "-w"), args)
            ProcessResult(128, null, denied = true)
        }
        assertEquals("keychain_denied", locator.locate()?.errorCode)
    }

    @Test
    fun plistEscapesPathsAndChecksCadence() {
        val text = launchAgentPlist(Path.of("/java"), Path.of("/A&B/jar"), Path.of("/log"), 600)
        assertTrue(text.contains("/A&amp;B/jar"))
        assertTrue(text.contains("<integer>600</integer>"))
        assertFailsWith<IllegalArgumentException> { launchAgentPlist(Path.of("/java"), Path.of("/jar"), Path.of("/log"), 299) }
    }

    private fun store() = FileSecretStore(folder.root.toPath().resolve("synthetic-secrets.json"))
    private fun locator(id: AgentId) = object : CredentialLocator {
        override val agentId = id
        override fun locate() = LocatedCredentials("file", credentials)
    }
    private fun provider(id: AgentId, fetch: suspend (ProviderContext) -> AgentQuota) = object : QuotaProvider {
        override val id = id
        override val displayName = id.value
        override val credentialSpec = CredentialSpec(emptyList())
        override suspend fun fetchQuota(ctx: ProviderContext) = fetch(ctx)
    }
    private class MemorySink : SnapshotSink {
        override val id = "memory"
        lateinit var payload: ByteArray
        override suspend fun publish(payload: ByteArray, contentType: String) {
            assertEquals("application/json", contentType)
            this.payload = payload
        }
    }
}
