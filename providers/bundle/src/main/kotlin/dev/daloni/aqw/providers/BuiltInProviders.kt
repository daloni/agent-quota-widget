package dev.daloni.aqw.providers

import dev.daloni.aqw.provider.ProviderRegistry
import dev.daloni.aqw.provider.QuotaProvider
import dev.daloni.aqw.providers.claude.ClaudeProvider
import dev.daloni.aqw.providers.codex.CodexProvider

object BuiltInProviders {
    val all: List<QuotaProvider> = listOf(ClaudeProvider(), CodexProvider())

    fun registry() = ProviderRegistry(all)
}
