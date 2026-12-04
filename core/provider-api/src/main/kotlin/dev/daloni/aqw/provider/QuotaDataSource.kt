package dev.daloni.aqw.provider

import dev.daloni.aqw.model.*
import kotlin.time.Clock
import kotlin.time.Instant

/** A source of complete snapshots for the app (direct or remote). */
interface QuotaDataSource {
    val id: String                       // "direct", "remote:gist", ...
    suspend fun load(): QuotaSnapshot
}
