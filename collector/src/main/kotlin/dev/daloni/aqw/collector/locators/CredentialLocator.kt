package dev.daloni.aqw.collector.locators

import dev.daloni.aqw.collector.ProcessRunner
import dev.daloni.aqw.model.AgentId
import dev.daloni.aqw.provider.CredentialImporter
import dev.daloni.aqw.provider.ProviderCredentials
import dev.daloni.aqw.providers.claude.ClaudeImporters
import dev.daloni.aqw.providers.codex.CodexImporters
import java.nio.file.Files
import java.nio.file.Path

internal interface CredentialLocator {
    val agentId: AgentId
    fun locate(): LocatedCredentials?
}

internal class LocatedCredentials(val source: String, val credentials: ProviderCredentials?, val errorCode: String? = null)

internal class ClaudeKeychainLocator(private val runner: ProcessRunner) : CredentialLocator {
    override val agentId = AgentId.CLAUDE

    override fun locate(): LocatedCredentials? {
        val result = runner.run(listOf("/usr/bin/security", "find-generic-password", "-s", "Claude Code-credentials", "-w"))
        return when {
            result.denied -> LocatedCredentials("keychain", null, "keychain_denied")
            result.code == 0 -> result.output?.let { ClaudeImporters.import(it.reveal()) }
                ?.let { LocatedCredentials("keychain", it) }
            else -> null
        }
    }
}

internal class FileCredentialLocator(
    override val agentId: AgentId,
    private val file: Path,
    private val importer: CredentialImporter,
) : CredentialLocator {
    override fun locate(): LocatedCredentials? =
        if (Files.isRegularFile(file)) importer.import(Files.readString(file))?.let { LocatedCredentials("file", it) } else null
}

internal fun locators(home: Path, env: Map<String, String>, mac: Boolean, runner: ProcessRunner): List<CredentialLocator> {
    val claudeDir = env["CLAUDE_CONFIG_DIR"]?.takeIf(String::isNotBlank)?.let(Path::of) ?: home.resolve(".claude")
    val codexDir = env["CODEX_HOME"]?.takeIf(String::isNotBlank)?.let(Path::of) ?: home.resolve(".codex")
    return buildList {
        if (mac) add(ClaudeKeychainLocator(runner))
        add(FileCredentialLocator(AgentId.CLAUDE, claudeDir.resolve(".credentials.json"), ClaudeImporters))
        add(FileCredentialLocator(AgentId.CODEX, codexDir.resolve("auth.json"), CodexImporters))
    }
}
