package dev.daloni.aqw.providers.claude

import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import kotlin.time.Instant

internal fun parseClaudeTimestamp(text: String?): Instant? = try {
    text?.let { OffsetDateTime.parse(it).toInstant() }?.let {
        Instant.fromEpochSeconds(it.epochSecond, it.nano)
    }
} catch (_: DateTimeParseException) {
    null
}
