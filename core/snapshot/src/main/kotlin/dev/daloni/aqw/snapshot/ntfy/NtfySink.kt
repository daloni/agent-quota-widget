package dev.daloni.aqw.snapshot.ntfy

import dev.daloni.aqw.provider.*
import dev.daloni.aqw.snapshot.*

class NtfySink(
    private val transport: HttpTransport,
    topic: String,
    server: String = "https://ntfy.sh",
    private val token: Secret? = null,
) : SnapshotSink {
    override val id = "ntfy"
    private val url = ntfyUrl(server, topic)

    override suspend fun publish(payload: ByteArray, contentType: String) {
        transport.execute(HttpRequest("POST", url, endpointHeaders(token) + ("X-Title" to "aqw-snapshot"),
            payload, "text/plain; charset=utf-8")).requireSuccess()
    }
}

internal fun ntfyUrl(server: String, topic: String): String {
    val uri = endpointUri(server)
    require(uri.rawQuery == null && topic.matches(Regex("[A-Za-z0-9_-]{1,64}"))) { "Invalid ntfy server or topic" }
    return server.trimEnd('/') + "/" + topic
}
