package dev.daloni.aqw.widget

import dev.daloni.aqw.model.*
import kotlin.test.*
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class WidgetStateMapperTest {
    private val now = Instant.parse("2026-12-04T18:00:00Z")
    private val window = QuotaWindow("session", WindowKind.SESSION, "5h", 37.0, now + 15.minutes)
    private val agent = AgentQuota(AgentId.CLAUDE, "Claude Code", status = QuotaStatus.OK, windows = listOf(window), fetchedAt = now)

    @Test
    fun mapsFreshAndAgedData() {
        val row = state(agent).rows.single()
        assertNull(row.badge)
        assertEquals(63.0, row.bars.single().remaining)
        assertEquals("resets 18:15", row.bars.single().resetText)
        val stale = state(agent.copy(fetchedAt = now - 60.minutes)).rows.single()
        assertEquals("Stale", stale.badge)
        assertTrue(stale.bars.single().dimmed)
    }

    @Test
    fun formatsResetTimesInLocalZone() {
        val weekly = window.copy(id = "weekly", kind = WindowKind.WEEKLY, label = "Week", resetsAt = Instant.parse("2026-12-10T15:00:00Z"))
        val far = window.copy(id = "far", kind = WindowKind.WEEKLY, label = "Week", resetsAt = Instant.parse("2026-12-20T15:00:00Z"))
        val bars = toWidgetState(snap(agent.copy(windows = listOf(window, weekly, far))), now,
            zone = java.time.ZoneId.of("Europe/Madrid"), locale = java.util.Locale.ENGLISH).rows.single().bars
        assertEquals(listOf("resets 19:15", "resets Thu 16:00", "resets Sun 20 Dec 16:00"), bars.map { it.resetText })
    }

    @Test
    fun keepsLastKnownBarsAndShowsErrorStates() {
        val auth = state(agent.copy(status = QuotaStatus.AUTH_EXPIRED)).rows.single()
        assertEquals("Re-auth", auth.badge)
        assertEquals(63.0, auth.bars.single().remaining)
        assertTrue(auth.bars.single().dimmed)
        val limited = state(agent.copy(status = QuotaStatus.RATE_LIMITED)).rows.single()
        assertEquals("Rate limited", limited.badge)
        assertEquals(63.0, limited.bars.single().remaining)
    }

    @Test
    fun expiredWindowShowsUnknownAndEmptyStateHasSetupText() {
        val expired = state(agent.copy(windows = listOf(window.copy(resetsAt = now - 1.minutes)))).rows.single().bars.single()
        assertNull(expired.remaining)
        assertEquals("reset — ?", expired.resetText)
        assertEquals("Tap to set up", toWidgetState(null, now).emptyText)
    }

    @Test
    fun ordersAgentsAndHidesScopedWindows() {
        val codex = agent.copy(agentId = AgentId.CODEX, displayName = "Codex")
        val scoped = window.copy(id = "weekly:opus", kind = WindowKind.WEEKLY_SCOPED)
        val snapshot = snap(codex, agent.copy(windows = listOf(window, scoped)))
        val rows = toWidgetState(snapshot, now, config = WidgetConfig(showScoped = false)).rows
        assertEquals(listOf("Claude Code", "Codex"), rows.map { it.agentName })
        assertEquals(1, rows.first().bars.size)
    }

    private fun state(vararg agents: AgentQuota) =
        toWidgetState(snap(*agents), now, zone = java.time.ZoneOffset.UTC, locale = java.util.Locale.ENGLISH)
    private fun snap(vararg agents: AgentQuota) =
        QuotaSnapshot(generatedAt = now, source = SnapshotSource(SourceKind.DIRECT, "aqw-android/0.1.0"), agents = agents.toList())
}

class QuotaLevelTest {
    @Test
    fun thresholds() {
        assertEquals(QuotaLevel.PLENTY, QuotaLevel.of(31.0))
        assertEquals(QuotaLevel.LOW, QuotaLevel.of(30.0))
        assertEquals(QuotaLevel.LOW, QuotaLevel.of(11.0))
        assertEquals(QuotaLevel.CRITICAL, QuotaLevel.of(10.0))
        assertEquals(QuotaLevel.CRITICAL, QuotaLevel.of(0.0))
    }
}
