package dev.daloni.aqw.snapshot

import dev.daloni.aqw.provider.Secret
import dev.daloni.aqw.snapshot.gist.validateGistId
import dev.daloni.aqw.snapshot.ntfy.ntfyUrl
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

sealed interface SinkCoordinates {
    data class Gist(val id: String) : SinkCoordinates {
        init { validateGistId(id) }
    }
    class Http(val url: String) : SinkCoordinates {
        init { endpointUri(url) }
        override fun toString() = "Http"
    }
    class Ntfy(val server: String, val topic: String) : SinkCoordinates {
        init { ntfyUrl(server, topic) }
        override fun toString() = "Ntfy"
    }
}

class PairingUri(val sink: SinkCoordinates, val key: Secret? = null, val kid: String? = null) {
    init {
        require((key == null && kid == null) || (key != null && kid != null && kid.length in 1..32)) {
            "Encryption pairing needs a key and key ID"
        }
        key?.reveal()?.let(SnapshotCrypto::decodeKey)
    }

    fun format(): String {
        val values = linkedMapOf("v" to "1")
        when (val target = sink) {
            is SinkCoordinates.Gist -> values.putAll(mapOf("sink" to "gist", "id" to target.id))
            is SinkCoordinates.Http -> values.putAll(mapOf("sink" to "http", "url" to target.url))
            is SinkCoordinates.Ntfy -> values.putAll(mapOf("sink" to "ntfy", "server" to target.server, "topic" to target.topic))
        }
        key?.let { values["key"] = it.reveal() }
        kid?.let { values["kid"] = it }
        return "aqw://pair?" + values.entries.joinToString("&") { (key, value) ->
            "$key=${URLEncoder.encode(value, "UTF-8")}"
        }
    }

    companion object {
        fun parse(text: String): PairingUri? = runCatching {
            val uri = URI(text.trim())
            require(uri.scheme == "aqw" && uri.rawAuthority == "pair" &&
                uri.rawPath.isNullOrEmpty() && uri.fragment == null)
            val values = mutableMapOf<String, String>()
            requireNotNull(uri.rawQuery).split('&').forEach {
                val pair = it.split('=', limit = 2)
                require(pair.size == 2 && values.put(pair[0], URLDecoder.decode(pair[1], "UTF-8")) == null)
            }
            require(values.remove("v") == "1")
            val sink = when (values.remove("sink")) {
                "gist" -> SinkCoordinates.Gist(requireNotNull(values.remove("id")))
                "http" -> SinkCoordinates.Http(requireNotNull(values.remove("url")))
                "ntfy" -> SinkCoordinates.Ntfy(values.remove("server") ?: "https://ntfy.sh", requireNotNull(values.remove("topic")))
                else -> return null
            }
            val key = values.remove("key")?.let(::Secret)
            val kid = values.remove("kid")
            require(values.isEmpty())
            PairingUri(sink, key, kid)
        }.getOrNull()
    }
}
