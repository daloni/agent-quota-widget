package dev.daloni.aqw.datasource.remote

import dev.daloni.aqw.model.*
import dev.daloni.aqw.provider.QuotaDataSource
import dev.daloni.aqw.provider.Secret
import dev.daloni.aqw.snapshot.*
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

class RemoteSnapshotException(val code: String, message: String) : IOException(message)

class RemoteSnapshotDataSource(
    private val reader: SnapshotReader,
    private val key: suspend () -> Secret? = { null },
    private val kid: String? = null,
    private val clock: Clock = Clock.System,
) : QuotaDataSource {
    override val id = "remote:${reader.id}"
    private val lock = Mutex()
    private var etag: String? = null
    private var digest: ByteArray? = null
    private var cached: QuotaSnapshot? = null

    override suspend fun load(): QuotaSnapshot = lock.withLock {
        val response = try {
            reader.read(etag)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            throw RemoteSnapshotException("remote_unavailable", "Could not read the collector snapshot.")
        }
        val result = when (response) {
            ReadResult.NotModified -> cached ?: throw RemoteSnapshotException("remote_empty", "The collector has not published a snapshot.")
            is ReadResult.Data -> {
                val hash = MessageDigest.getInstance("SHA-256").digest(response.bytes)
                val old = cached
                val next = if (old != null && digest?.contentEquals(hash) == true) old else decode(response.bytes)
                cached = next
                digest = hash
                etag = response.etag
                next
            }
        }
        val threshold = maxOf(1800L, result.source.intervalSeconds?.coerceIn(60, Int.MAX_VALUE.toLong())?.times(3) ?: 2700L)
            .seconds
        val now = clock.now()
        result.copy(agents = result.agents.map { agent ->
            if (agent.status == QuotaStatus.OK && (now - result.generatedAt > threshold || now - agent.fetchedAt > threshold)) {
                agent.copy(status = QuotaStatus.STALE)
            } else agent
        })
    }

    private suspend fun decode(bytes: ByteArray): QuotaSnapshot = when (val result = SnapshotCodec.decode(bytes)) {
        is DecodeResult.Envelope -> {
            val secret = key() ?: throw RemoteSnapshotException("remote_key_missing", "Pair the phone with the collector again.")
            if (kid != null && kid != result.envelope.kid) {
                throw RemoteSnapshotException("remote_key_mismatch", "The collector rotated its key. Pair the phone again.")
            }
            val plaintext = try {
                SnapshotCrypto.decrypt(result.envelope, SnapshotCrypto.decodeKey(secret.reveal()))
            } catch (_: Exception) {
                throw RemoteSnapshotException("remote_decrypt", "Unable to decrypt the snapshot. Check the pairing key.")
            }
            plain(SnapshotCodec.decode(plaintext))
        }
        else -> {
            if (result is DecodeResult.Plain && (kid != null || key() != null)) {
                throw RemoteSnapshotException("remote_plaintext", "The paired collector returned an unencrypted snapshot.")
            }
            plain(result)
        }
    }

    private fun plain(result: DecodeResult): QuotaSnapshot = when (result) {
        is DecodeResult.Plain -> result.snapshot
        is DecodeResult.UnsupportedVersion -> throw RemoteSnapshotException(
            "remote_version", "Update the app to read snapshot version ${result.version}.",
        )
        else -> throw RemoteSnapshotException("remote_invalid", "The collector returned an invalid snapshot.")
    }
}
