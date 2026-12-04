package dev.daloni.aqw.providers.claude

import dev.daloni.aqw.model.*
import dev.daloni.aqw.provider.slug
import kotlinx.serialization.json.*
import kotlin.time.Instant

internal fun ClaudeUsageDto.toQuota(extras: Map<String, String>, now: Instant): AgentQuota {
    val session = fiveHour.window("session", WindowKind.SESSION, "5h", 18_000)
    val weekly = sevenDay.window("weekly", WindowKind.WEEKLY, "Week", 604_800)
        ?: sevenDayOauthApps.window("weekly", WindowKind.WEEKLY, "Week", 604_800)
    val flatScoped = listOfNotNull(
        sevenDayOpus.window("weekly:opus", WindowKind.WEEKLY_SCOPED, "Opus week", 604_800, "Opus"),
        sevenDaySonnet.window("weekly:sonnet", WindowKind.WEEKLY_SCOPED, "Sonnet week", 604_800, "Sonnet"),
    )
    val structured = limits.orEmpty().mapNotNull { (it as? JsonObject)?.toWindow() }.associateBy { it.id }
    val scoped = flatScoped.associateBy { it.id } + structured.filterValues { it.kind == WindowKind.WEEKLY_SCOPED }
    val windows = listOfNotNull(session ?: structured["session"], weekly ?: structured["weekly"]) + scoped.values
    val plan = when (extras["rate_limit_tier"]) {
        "default_claude_max_5x" -> "max_5x"
        "default_claude_max_20x" -> "max_20x"
        else -> extras["subscription_type"]?.lowercase()?.takeIf { it in setOf("pro", "max", "team", "enterprise") }
    }
    val credits = extraUsage?.takeIf { it.enabled == true }?.let {
        Credits(currency = it.currency?.takeIf { code -> code.matches(Regex("[A-Z]{3}")) }, used = it.used, limit = it.limit)
    }
    return AgentQuota(
        AgentId.CLAUDE, "Claude Code", plan, status = QuotaStatus.OK, windows = windows,
        credits = credits, fetchedAt = now,
        error = if (windows.isEmpty()) QuotaError("no_limits", "No quota windows are available.") else null,
    )
}

private fun WindowDto?.window(id: String, kind: WindowKind, label: String, seconds: Long, scope: String? = null) =
    this?.utilization.percent()?.let { QuotaWindow(id, kind, label, it, parseClaudeTimestamp(this?.resetsAt), seconds, scope) }

private fun JsonObject.toWindow(): QuotaWindow? {
    val percent = this["percent"].percent() ?: return null
    val resetsAt = parseClaudeTimestamp(text("resets_at"))
    return when (text("kind")) {
        "session" -> QuotaWindow("session", WindowKind.SESSION, "5h", percent, resetsAt, 18_000)
        "weekly_all" -> QuotaWindow("weekly", WindowKind.WEEKLY, "Week", percent, resetsAt, 604_800)
        "weekly_scoped" -> {
            val model = ((this["scope"] as? JsonObject)?.get("model") as? JsonObject) ?: return null
            val name = model.text("display_name") ?: model.text("id") ?: return null
            val rawId = slug(model.text("id") ?: name)
            if (rawId == "all-models" || rawId.endsWith("-all-models") || slug(name) == "all-models") return null
            val id = rawId.removePrefix("claude-").take(57).ifEmpty { return null }
            QuotaWindow("weekly:$id", WindowKind.WEEKLY_SCOPED, "${name.take(43)} week", percent, resetsAt, 604_800, name.take(64))
        }
        else -> null
    }
}

private fun JsonObject.text(name: String): String? =
    (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf(String::isNotBlank)

private fun JsonElement?.percent(): Double? =
    (this as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull?.takeIf(Double::isFinite)?.coerceIn(0.0, 100.0)
