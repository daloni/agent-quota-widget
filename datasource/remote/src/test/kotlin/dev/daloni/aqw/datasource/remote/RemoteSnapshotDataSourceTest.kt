package dev.daloni.aqw.datasource.remote

import dev.daloni.aqw.model.*
import dev.daloni.aqw.provider.Secret
import dev.daloni.aqw.snapshot.*
import kotlin.test.*
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest

class RemoteSnapshotDataSourceTest {
    private var now = Instant.parse("2026-12-04T18:00:00Z")
    private val clock = object : Clock { override fun now() = now }
    private val snapshot = QuotaSnapshot(generatedAt = now,
        source = SnapshotSource(SourceKind.COLLECTOR, "aqw-collector/0.1.0", intervalSeconds = 600),
        agents = listOf(AgentQuota(AgentId.CLAUDE, "Claude Code", status = QuotaStatus.OK, fetchedAt = now)))

    @Test
    fun cachesEtagAndAgesCachedData() = runTest {
        val reader = reader {
            if (it == null) ReadResult.Data(SnapshotCodec.encode(snapshot), "tag")
            else {
                assertEquals("tag", it)
                ReadResult.NotModified
            }
        }
        val source = RemoteSnapshotDataSource(reader, clock = clock)
        assertEquals(snapshot, source.load())
        now = Instant.parse("2026-12-04T18:31:00Z")
        assertEquals(QuotaStatus.STALE, source.load().agents.single().status)
    }

    @Test
    fun decryptsAndHandlesKeyRotation() = runTest {
        val key = SnapshotCrypto.newKey()
        val envelope = SnapshotCrypto.encrypt(SnapshotCodec.encode(snapshot), key, "k2")
        val reader = reader { ReadResult.Data(SnapshotCodec.encode(envelope), "tag") }
        val secret = Secret(SnapshotCrypto.encodeKey(key))
        assertEquals(snapshot, RemoteSnapshotDataSource(reader, { secret }, "k2", clock).load())
        val result = assertFailsWith<RemoteSnapshotException> { RemoteSnapshotDataSource(reader, { secret }, "k1", clock).load() }
        assertEquals("remote_key_mismatch", result.code)
    }

    @Test
    fun reportsUnsupportedVersion() = runTest {
        val reader = reader { ReadResult.Data("""{"schema_version":2}""".encodeToByteArray(), null) }
        val error = assertFailsWith<RemoteSnapshotException> { RemoteSnapshotDataSource(reader, clock = clock).load() }
        assertEquals("remote_version", error.code)
    }

    private fun reader(get: (String?) -> ReadResult): SnapshotReader = object : SnapshotReader {
        override val id = "fake"
        override suspend fun read(previousEtag: String?) = get(previousEtag)
    }
}
