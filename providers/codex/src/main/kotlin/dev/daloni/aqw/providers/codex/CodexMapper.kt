package dev.daloni.aqw.providers.codex

import dev.daloni.aqw.model.*
import dev.daloni.aqw.provider.Redactor
import dev.daloni.aqw.provider.slug
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

internal fun RateLimitStatusPayloadDto.toQuota(extras: Map<String, String>, now: Instant): AgentQuota {
    val windows = rateLimit.windows(now) + additional.orEmpty().filterNotNull().flatMap { item ->
        val feature = slug(item.meteredFeature ?: item.limitName.orEmpty()).take(48)
        val label = Redactor.redact(item.limitName ?: item.meteredFeature.orEmpty()).take(64)
        if (feature.isEmpty() || label.isBlank()) emptyList() else item.rateLimit.windows(now, "extra:$feature:", label)
    }
    val mappedCredits = credits?.takeIf { it.hasCredits == true || it.unlimited == true }?.let {
        Credits(unlimited = it.unlimited, balance = (it.balance as? JsonPrimitive)?.doubleOrNull?.takeIf(Double::isFinite))
    }
    val plan = (planType ?: extras["plan"])?.lowercase()?.takeIf { it.matches(Regex("[a-z0-9_+-]{1,64}")) }
    return AgentQuota(AgentId.CODEX, "Codex", plan, status = QuotaStatus.OK,
        windows = windows.distinctBy { it.id }, credits = mappedCredits, fetchedAt = now,
        error = reachedType?.type?.let(::slug)?.takeIf(String::isNotEmpty)?.let {
            QuotaError("limit:${it.replace('-', '_').take(58)}", "The service reports a quota limit.")
        })
}

private fun RateLimitDetailsDto?.windows(now: Instant, prefix: String = "", scope: String? = null): List<QuotaWindow> =
    if (this == null) emptyList() else listOfNotNull(
        primary?.toWindow(prefix + "primary", now, limitReached, scope),
        secondary?.toWindow(prefix + "secondary", now, limitReached, scope),
    )

private fun WindowSnapshotDto.toWindow(id: String, now: Instant, reached: Boolean?, scope: String?): QuotaWindow? {
    val percent = usedPercent?.takeIf(Double::isFinite)?.coerceIn(0.0, 100.0) ?: return null
    val length = limitWindowSeconds?.takeIf { it > 0 }
    val kind = when (length) {
        in 1L..21_600L -> WindowKind.SESSION
        in 518_400L..691_200L -> if (scope == null) WindowKind.WEEKLY else WindowKind.WEEKLY_SCOPED
        in 2_419_200L..2_678_400L -> if (scope == null) WindowKind.MONTHLY else WindowKind.OTHER
        else -> WindowKind.OTHER
    }
    val durationLabel = when (kind) {
        WindowKind.WEEKLY -> "Week"
        WindowKind.WEEKLY_SCOPED -> "week"
        WindowKind.MONTHLY -> "Month"
        else -> when {
            length == null -> if (id.endsWith("primary")) "Primary" else "Secondary"
            length % 3600 == 0L -> "${length / 3600}h"
            length % 60 == 0L -> "${length / 60}m"
            else -> "${length}s"
        }
    }
    val label = scope?.let { "${it.take(47 - durationLabel.length)} $durationLabel" } ?: durationLabel
    val reset = resetAt?.let { Instant.fromEpochSeconds(it) }
        ?: resetAfterSeconds?.takeIf { it >= 0 }?.let { now + it.seconds }
    return QuotaWindow(id, kind, label, percent, reset, length, scope, reached)
}
