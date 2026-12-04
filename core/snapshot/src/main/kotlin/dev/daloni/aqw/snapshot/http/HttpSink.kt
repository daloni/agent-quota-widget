package dev.daloni.aqw.snapshot.http

import dev.daloni.aqw.provider.*
import dev.daloni.aqw.snapshot.*

class HttpSink(
    private val transport: HttpTransport,
    private val url: String,
    private val token: Secret? = null,
) : SnapshotSink {
    override val id = "http"
    init { endpointUri(url) }

    override suspend fun publish(payload: ByteArray, contentType: String) {
        transport.execute(HttpRequest("PUT", url, endpointHeaders(token), payload, contentType)).requireSuccess()
    }
}
