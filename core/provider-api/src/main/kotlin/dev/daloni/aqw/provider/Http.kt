package dev.daloni.aqw.provider

import dev.daloni.aqw.model.*
import kotlin.time.Clock
import kotlin.time.Instant

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import kotlin.time.Duration.Companion.seconds

data class HttpRequest(
    val method: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val body: ByteArray? = null,
    val contentType: String? = null,
) {
    override fun toString(): String = "HttpRequest(method=\$method)"
}
data class HttpResponse(val code: Int, val headers: Map<String, List<String>>, val body: ByteArray) {
    fun header(name: String): String? = headers.entries.firstOrNull { it.key.equals(name, true) }?.value?.firstOrNull()
    fun bodyString(): String = body.decodeToString()
}
fun interface HttpTransport { suspend fun execute(request: HttpRequest): HttpResponse }

object RetryAfter {
    fun parse(value: String?, now: Instant): Instant? {
        val text = value?.trim() ?: return null
        text.toLongOrNull()?.let { seconds ->
            return if (seconds < 0) null else now + seconds.seconds
        }
        return try {
            Instant.parse(ZonedDateTime.parse(text, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toString())
        } catch (_: DateTimeParseException) {
            null
        }
    }
}
