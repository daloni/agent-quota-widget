package dev.daloni.aqw.widget

import dev.daloni.aqw.model.*
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

fun toWidgetState(
    snapshot: QuotaSnapshot?,
    now: Instant,
    staleness: Duration? = null,
    config: WidgetConfig = WidgetConfig(),
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): WidgetState {
    if (snapshot == null || snapshot.agents.isEmpty()) return WidgetState()
    val threshold = staleness ?: maxOf(1800L, (snapshot.source.intervalSeconds ?: 900L).coerceIn(60, Int.MAX_VALUE.toLong()) * 3).seconds
    val rows = snapshot.agents.sortedBy { it.agentId.value }.map { agent ->
        val stale = agent.status == QuotaStatus.STALE || now - agent.fetchedAt > threshold
        val badge = when (agent.status) {
            QuotaStatus.OK -> if (stale) "Stale" else null
            QuotaStatus.STALE -> "Stale"
            QuotaStatus.AUTH_MISSING -> "Set up"
            QuotaStatus.AUTH_EXPIRED -> if (agent.error?.code == "scope_missing") "Missing scope" else "Re-auth"
            QuotaStatus.RATE_LIMITED -> "Rate limited"
            QuotaStatus.ERROR -> "!"
            QuotaStatus.UNKNOWN -> "Unknown"
        }
        val selection = config.pinned[agent.agentId]
        val bars = agent.windows.mapNotNull { window ->
            val scoped = window.scope != null || window.kind == WindowKind.WEEKLY_SCOPED
            if (selection?.contains(window.id) == false || (!config.showScoped && scoped)) return@mapNotNull null
            val expired = window.isExpired(now)
            WidgetBar(
                window.label, window.usedPercent.takeUnless { expired }?.let { (100.0 - it).coerceIn(0.0, 100.0) },
                window.resetsAt?.let { if (expired) "reset — ?" else "resets ${resetTime(it, now, zone, locale)}" },
                stale || agent.status in setOf(QuotaStatus.AUTH_MISSING, QuotaStatus.AUTH_EXPIRED, QuotaStatus.UNKNOWN),
                scoped,
            )
        }
        WidgetRow(agent.displayName, badge, bars)
    }
    return WidgetState(rows, "updated ${shortTime(now - snapshot.generatedAt)} ago")
}

private fun shortTime(duration: Duration): String {
    val minutes = duration.inWholeMinutes.coerceAtLeast(0)
    return when {
        minutes >= 1440 -> "${minutes / 1440} d"
        minutes >= 60 -> "${minutes / 60} h"
        else -> "$minutes min"
    }
}

/** Absolute local reset time: "18:15" today, "Thu 16:00" within a week, "Thu 11 Dec 16:00" beyond. */
private fun resetTime(at: Instant, now: Instant, zone: ZoneId, locale: Locale): String {
    val target = java.time.Instant.ofEpochSecond(at.epochSeconds).atZone(zone)
    val today = java.time.Instant.ofEpochSecond(now.epochSeconds).atZone(zone).toLocalDate()
    val pattern = when {
        target.toLocalDate() == today -> "HH:mm"
        target.toLocalDate() < today.plusDays(7) -> "EEE HH:mm"
        else -> "EEE d MMM HH:mm"
    }
    return target.format(DateTimeFormatter.ofPattern(pattern, locale))
}
