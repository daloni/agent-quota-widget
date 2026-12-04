package dev.daloni.aqw.widget

import dev.daloni.aqw.model.AgentId

data class WidgetConfig(val showScoped: Boolean = true, val pinned: Map<AgentId, Set<String>> = emptyMap())

data class WidgetState(
    val rows: List<WidgetRow> = emptyList(),
    val updatedText: String = "",
    val emptyText: String = "Tap to set up",
)

data class WidgetRow(val agentName: String, val badge: String?, val bars: List<WidgetBar>)
data class WidgetBar(
    val label: String,
    /** Percentage of the window still available (100 - used). */
    val remaining: Double?,
    val resetText: String?,
    val dimmed: Boolean,
    val scoped: Boolean,
)
