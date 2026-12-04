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
        assertEquals(37.0, row.bars.single().percent)
        assertEquals("resets in 15 min", row.bars.single().resetText)
        val stale = state(agent.copy(fetchedAt = now - 60.minutes)).rows.single()
        assertEquals("Stale", stale.badge)
        assertTrue(stale.bars.single().dimmed)
    }

    @Test
    fun keepsLastKnownBarsAndShowsErrorStates() {
        val auth = state(agent.copy(status = QuotaStatus.AUTH_EXPIRED)).rows.single()
        assertEquals("Re-auth", auth.badge)
        assertEquals(37.0, auth.bars.single().percent)
        assertTrue(auth.bars.single().dimmed)
        val limited = state(agent.copy(status = QuotaStatus.RATE_LIMITED)).rows.single()
        assertEquals("Rate limited", limited.badge)
        assertEquals(37.0, limited.bars.single().percent)
    }

    @Test
    fun expiredWindowShowsUnknownAndEmptyStateHasSetupText() {
        val expired = state(agent.copy(windows = listOf(window.copy(resetsAt = now - 1.minutes)))).rows.single().bars.single()
        assertNull(expired.percent)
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

    private fun state(vararg agents: AgentQuota) = toWidgetState(snap(*agents), now)
    private fun snap(vararg agents: AgentQuota) =
        QuotaSnapshot(generatedAt = now, source = SnapshotSource(SourceKind.DIRECT, "aqw-android/0.1.0"), agents = agents.toList())
}
