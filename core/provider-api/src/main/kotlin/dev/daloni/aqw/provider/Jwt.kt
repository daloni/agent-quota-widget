package dev.daloni.aqw.provider

import dev.daloni.aqw.model.AqwJson
import java.util.Base64
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlin.time.Instant

object Jwt {
    fun decodePayload(jwt: Secret): JsonObject? = runCatching {
        val parts = jwt.reveal().split('.', limit = 4)
        if (parts.size != 3) return null
        val decoded = Base64.getUrlDecoder().decode(parts[1]).decodeToString()
        AqwJson.parseToJsonElement(decoded) as? JsonObject
    }.getOrNull()

    fun expOf(jwt: Secret): Instant? =
        (decodePayload(jwt)?.get("exp") as? JsonPrimitive)?.longOrNull?.let { Instant.fromEpochSeconds(it) }
}
