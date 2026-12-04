package dev.daloni.aqw.snapshot.http

import dev.daloni.aqw.provider.*
import dev.daloni.aqw.snapshot.*

class HttpReader(
    private val transport: HttpTransport,
    private val url: String,
    private val token: Secret? = null,
) : SnapshotReader {
    override val id = "http"
    init { endpointUri(url) }

    override suspend fun read(previousEtag: String?): ReadResult {
        val response = transport.execute(HttpRequest("GET", url, endpointHeaders(token, previousEtag)))
        if (response.code == 304) return ReadResult.NotModified
        return ReadResult.Data(response.requireSuccess().body, response.header("ETag"))
    }
}
