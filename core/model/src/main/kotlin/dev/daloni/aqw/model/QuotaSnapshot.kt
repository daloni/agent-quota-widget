package dev.daloni.aqw.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Instant

import dev.daloni.aqw.model.serial.*

const val SNAPSHOT_SCHEMA_VERSION = 1

@Serializable
data class QuotaSnapshot(
    @SerialName("schema_version") val schemaVersion: Int = SNAPSHOT_SCHEMA_VERSION,
    @SerialName("generated_at") @Serializable(InstantIso::class) val generatedAt: Instant,
    val source: SnapshotSource,
    val agents: List<AgentQuota>,
)

@Serializable
data class SnapshotSource(
    val kind: SourceKind,                 // DIRECT | COLLECTOR
    val producer: String,                 // e.g. "aqw-collector/0.1.0" or "aqw-android/0.1.0"
    val host: String? = null,             // optional, user-configurable label (never the real hostname by default)
    @SerialName("interval_seconds") val intervalSeconds: Long? = null, // producer's refresh cadence (for staleness)
)

@Serializable enum class SourceKind { @SerialName("direct") DIRECT, @SerialName("collector") COLLECTOR }
