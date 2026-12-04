package dev.daloni.aqw.snapshot.ntfy

import dev.daloni.aqw.model.AqwJson
import dev.daloni.aqw.provider.*
import dev.daloni.aqw.snapshot.*
import kotlinx.serialization.json.*

class NtfyReader(
    private val transport: HttpTransport,
    topic: String,
    server: String = "https://ntfy.sh",
    private val token: Secret? = null,
) : SnapshotReader {
    override val id = "ntfy"
    private val url = ntfyUrl(server, topic) + "/json?poll=1&since=latest"

    override suspend fun read(previousEtag: String?): ReadResult {
        val response = transport.execute(HttpRequest("GET", url, endpointHeaders(token))).requireSuccess()
        val message = response.bodyString().lineSequence().mapNotNull { line ->
            runCatching {
                val event = AqwJson.parseToJsonElement(line).jsonObject
                if (event["event"]?.jsonPrimitive?.contentOrNull == "message") {
                    event["message"]?.jsonPrimitive?.contentOrNull
                } else null
            }.getOrNull()
        }.lastOrNull()
        return message?.let { ReadResult.Data(it.encodeToByteArray(), null) } ?: ReadResult.NotModified
    }
}
