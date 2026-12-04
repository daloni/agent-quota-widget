package dev.daloni.aqw.provider

import dev.daloni.aqw.model.*
import kotlin.time.Clock
import kotlin.time.Instant

/** Describes what the user can paste / what importers can parse, so the UI is generic. */
data class CredentialSpec(
    val fields: List<CredentialField>,
    /** Parses a pasted blob (e.g. whole ~/.codex/auth.json or .credentials.json) into credentials. */
    val importers: List<CredentialImporter> = emptyList(),
)

data class CredentialField(
    val key: String,              // "access_token", "refresh_token", "account_id"
    val label: String,
    val secret: Boolean,
    val required: Boolean,
    val help: String? = null,
)

fun interface CredentialImporter {
    /** Returns null if the blob is not recognized. Must not log the blob. */
    fun import(blob: String): ProviderCredentials?
}
