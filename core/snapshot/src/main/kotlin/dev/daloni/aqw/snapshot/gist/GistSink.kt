package dev.daloni.aqw.snapshot.gist

import dev.daloni.aqw.model.AqwJson
import dev.daloni.aqw.provider.*
import dev.daloni.aqw.snapshot.*
import kotlinx.serialization.json.*

class GistSink(
    private val transport: HttpTransport,
    private val token: Secret,
    private val gistId: String? = null,
    private val baseUrl: String = "https://api.github.com",
) : SnapshotSink {
    override val id = "gist"

    override suspend fun publish(payload: ByteArray, contentType: String) {
        val url = gistEndpoint(baseUrl, requireNotNull(gistId) { "Missing Gist ID" })
        transport.execute(request("PATCH", url, payload)).requireSuccess()
    }

    suspend fun create(payload: ByteArray): String {
        val response = transport.execute(request("POST", gistEndpoint(baseUrl), payload)).requireSuccess()
        val document = AqwJson.parseToJsonElement(response.bodyString()).jsonObject
        return requireNotNull(document["id"]?.jsonPrimitive?.contentOrNull).also(::validateGistId)
    }

    private fun request(method: String, url: String, payload: ByteArray): HttpRequest {
        val document = buildJsonObject {
            if (method == "POST") {
                put("public", false)
                put("description", "Agent Quota Widget snapshot")
            }
            putJsonObject("files") {
                putJsonObject(GIST_FILE) { put("content", payload.decodeToString(throwOnInvalidSequence = true)) }
            }
        }
        return HttpRequest(method, url, gistHeaders(token), document.toString().encodeToByteArray(), "application/json")
    }
}

internal const val GIST_FILE = "aqw-snapshot.json"

internal fun validateGistId(id: String) {
    require(id.matches(Regex("[a-fA-F0-9]{1,64}"))) { "Invalid Gist ID" }
}

internal fun gistEndpoint(baseUrl: String, gistId: String? = null): String {
    endpointUri(baseUrl, allowTestHttp = true)
    gistId?.let(::validateGistId)
    return baseUrl.trimEnd('/') + "/gists" + (gistId?.let { "/$it" } ?: "")
}

internal fun gistHeaders(token: Secret?, etag: String? = null) =
    endpointHeaders(token, etag) + mapOf(
        "Accept" to "application/vnd.github+json",
        "X-GitHub-Api-Version" to "2022-11-28",
    )
