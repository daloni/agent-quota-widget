package dev.daloni.aqw.provider

import dev.daloni.aqw.model.*
import kotlin.time.Clock
import kotlin.time.Instant

/** A secret string that cannot leak via toString()/logs/serialization by accident. */
@JvmInline
value class Secret(private val raw: String) {
    fun reveal(): String = raw
    override fun toString(): String = "Secret(***${raw.length})"
}
