package dev.daloni.aqw.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Instant

import dev.daloni.aqw.model.serial.*

/** Stable, lowercase, [a-z0-9-] identifier of an agent: "claude", "codex", "opencode", ... */
@Serializable
@JvmInline
value class AgentId(val value: String) {
    init { require(REGEX.matches(value)) { "invalid AgentId" } }
    companion object {
        private val REGEX = Regex("^[a-z][a-z0-9-]{1,31}$")
        val CLAUDE = AgentId("claude")
        val CODEX = AgentId("codex")
    }
}
