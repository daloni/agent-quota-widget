package dev.daloni.aqw.model

import kotlinx.serialization.json.Json

val AqwJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
    coerceInputValues = true
}
