package dev.daloni.aqw.snapshot

import dev.daloni.aqw.provider.HttpResponse
import dev.daloni.aqw.provider.Secret
import java.io.IOException
import java.net.URI

interface SnapshotSink {
    val id: String
    suspend fun publish(payload: ByteArray, contentType: String)
}

interface SnapshotReader {
    val id: String
    suspend fun read(previousEtag: String?): ReadResult
}

sealed interface ReadResult {
    data object NotModified : ReadResult
    data class Data(val bytes: ByteArray, val etag: String?) : ReadResult
}

internal fun HttpResponse.requireSuccess(): HttpResponse {
    if (code !in 200..299) throw IOException("Snapshot request returned HTTP $code")
    return this
}

internal fun endpointHeaders(token: Secret?, etag: String? = null): Map<String, String> = buildMap {
    token?.let { put("Authorization", "Bearer ${it.reveal()}") }
    etag?.let { put("If-None-Match", it) }
}

internal fun endpointUri(url: String, allowTestHttp: Boolean = false): URI {
    val uri = runCatching { URI(url) }.getOrNull()
    require(uri != null && uri.host != null && uri.userInfo == null && uri.fragment == null &&
        (uri.scheme == "https" || (allowTestHttp && uri.scheme == "http" && uri.host in setOf("localhost", "127.0.0.1")))
    ) { "Invalid HTTPS endpoint" }
    return uri
}
