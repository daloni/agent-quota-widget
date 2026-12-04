package dev.daloni.aqw.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Instant

import dev.daloni.aqw.model.serial.*

@Serializable
data class QuotaWindow(
    /** Stable id within the agent, used by widget config: "session", "weekly", "weekly:opus", "primary", "extra:codex-spark:secondary", ... */
    val id: String,
    val kind: WindowKind,
    val label: String,                                   // human label: "5h", "Week", "Opus week"
    @SerialName("used_percent") val usedPercent: Double, // clamped 0..100
    @SerialName("resets_at") @Serializable(InstantIso::class) val resetsAt: Instant? = null,
    @SerialName("window_seconds") val windowSeconds: Long? = null,
    val scope: String? = null,                           // model/feature name for scoped windows ("Opus", "GPT-5-Codex-Spark")
    @SerialName("limit_reached") val limitReached: Boolean? = null,
)

@Serializable(with = WindowKindSerializer::class)
enum class WindowKind {
    @SerialName("session") SESSION,          // rolling short window (Claude 5h, Codex primary)
    @SerialName("weekly") WEEKLY,            // 7-day overall
    @SerialName("weekly_scoped") WEEKLY_SCOPED, // 7-day per model / feature
    @SerialName("monthly") MONTHLY,
    @SerialName("other") OTHER,
}
