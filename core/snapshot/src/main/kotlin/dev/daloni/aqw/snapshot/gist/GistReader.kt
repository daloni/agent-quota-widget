package dev.daloni.aqw.snapshot.gist

import dev.daloni.aqw.model.AqwJson
import dev.daloni.aqw.provider.*
import dev.daloni.aqw.snapshot.*
import java.io.IOException
import kotlinx.serialization.json.*

class GistReader(
    private val transport: HttpTransport,
    gistId: String,
    private val token: Secret? = null,
    baseUrl: String = "https://api.github.com",
) : SnapshotReader {
    override val id = "gist"
    private val url = gistEndpoint(baseUrl, gistId)
    private val apiOrigin = endpointUri(baseUrl, allowTestHttp = true)

    override suspend fun read(previousEtag: String?): ReadResult {
        val response = transport.execute(HttpRequest("GET", url, gistHeaders(token, previousEtag)))
        if (response.code == 304) return ReadResult.NotModified
        response.requireSuccess()
        val file = AqwJson.parseToJsonElement(response.bodyString()).jsonObject["files"]
            ?.jsonObject?.get(GIST_FILE)?.jsonObject ?: throw IOException("Gist snapshot file is missing")
        val bytes = if (file["truncated"]?.jsonPrimitive?.booleanOrNull == true) {
            val rawUrl = file["raw_url"]?.jsonPrimitive?.contentOrNull ?: throw IOException("Gist raw file is missing")
            val raw = endpointUri(rawUrl, allowTestHttp = apiOrigin.scheme == "http")
            require((raw.scheme == "https" && raw.host == "gist.githubusercontent.com") ||
                (raw.scheme == apiOrigin.scheme && raw.host == apiOrigin.host && raw.port == apiOrigin.port)) {
                "Invalid raw Gist origin"
            }
            transport.execute(HttpRequest("GET", rawUrl)).requireSuccess().body
        } else {
            file["content"]?.jsonPrimitive?.contentOrNull?.encodeToByteArray()
                ?: throw IOException("Gist snapshot content is missing")
        }
        return ReadResult.Data(bytes, response.header("ETag"))
    }
}
