package dev.daloni.aqw.app.ui.agent

import dev.daloni.aqw.provider.*

internal class AgentSetupViewModel(private val spec: CredentialSpec) {
    fun import(blob: String): ProviderCredentials? =
        spec.importers.firstNotNullOfOrNull { importer -> importer.import(blob) }

    fun fromFields(values: Map<String, String>): ProviderCredentials? {
        if (spec.fields.any { it.required && values[it.key].isNullOrBlank() }) return null
        val access = values["access_token"]?.trim()?.takeIf(String::isNotEmpty) ?: return null
        val token = Secret(access)
        val refresh = values["refresh_token"]?.trim()?.takeIf(String::isNotEmpty)?.let(::Secret)
        val extras = spec.fields.filter { it.key !in setOf("access_token", "refresh_token") && !it.secret }
            .mapNotNull { field -> values[field.key]?.trim()?.takeIf(String::isNotEmpty)?.let { field.key to it } }
            .toMap()
        return ProviderCredentials(token, refresh, Jwt.expOf(token), extras)
    }
}
