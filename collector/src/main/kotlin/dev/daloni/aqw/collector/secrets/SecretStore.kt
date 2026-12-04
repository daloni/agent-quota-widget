package dev.daloni.aqw.collector.secrets

import dev.daloni.aqw.collector.ProcessRunner
import dev.daloni.aqw.collector.config.writePrivateFile
import dev.daloni.aqw.model.AqwJson
import dev.daloni.aqw.provider.*
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlin.time.Instant

internal interface SecretStore {
    fun get(account: String): Secret?
    fun put(account: String, value: Secret)
    fun delete(account: String)
}

internal class MacKeychainSecretStore(private val runner: ProcessRunner) : SecretStore {
    override fun get(account: String): Secret? {
        val result = runner.run(listOf("/usr/bin/security", "find-generic-password", "-s", SERVICE, "-a", account, "-w"))
        return when (result.code) {
            0 -> result.output
            44 -> null
            else -> throw IOException("Collector Keychain item could not be read.")
        }
    }

    override fun put(account: String, value: Secret) {
        val result = runner.run(listOf("/usr/bin/security", "add-generic-password", "-U",
            "-s", SERVICE, "-a", account, "-w", value.reveal()))
        if (result.code != 0) throw IOException("Collector Keychain item could not be saved.")
    }

    override fun delete(account: String) {
        val result = runner.run(listOf("/usr/bin/security", "delete-generic-password", "-s", SERVICE, "-a", account))
        if (result.code !in setOf(0, 44)) throw IOException("Collector Keychain item could not be removed.")
    }

    private companion object {
        const val SERVICE = "dev.daloni.aqw.collector"
    }
}

internal class FileSecretStore(private val path: Path) : SecretStore {
    @Synchronized
    override fun get(account: String): Secret? = load()[account]?.let(::Secret)

    @Synchronized
    override fun put(account: String, value: Secret) = save(load() + (account to value.reveal()))

    @Synchronized
    override fun delete(account: String) = save(load() - account)

    private fun load(): Map<String, String> =
        if (Files.exists(path)) AqwJson.decodeFromString(Files.readString(path)) else emptyMap()

    private fun save(values: Map<String, String>) = writePrivateFile(path, AqwJson.encodeToString(values).encodeToByteArray())
}

@Serializable
private class OwnedCredential(
    val access: String,
    val refresh: String?,
    val expiresAt: String?,
    val extras: Map<String, String>,
)

internal fun SecretStore.getOwned(account: String): ProviderCredentials? = get(account)?.let {
    val value = AqwJson.decodeFromString<OwnedCredential>(it.reveal())
    ProviderCredentials(Secret(value.access), value.refresh?.let(::Secret), value.expiresAt?.let(Instant::parse), value.extras)
}

internal fun SecretStore.putOwned(account: String, credentials: ProviderCredentials) {
    val value = OwnedCredential(credentials.accessToken.reveal(), credentials.refreshToken?.reveal(),
        credentials.expiresAt?.toString(), credentials.extras)
    put(account, Secret(AqwJson.encodeToString(value)))
}
