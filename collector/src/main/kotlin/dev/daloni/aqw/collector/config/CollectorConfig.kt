package dev.daloni.aqw.collector.config

import dev.daloni.aqw.model.AqwJson
import dev.daloni.aqw.snapshot.SinkCoordinates
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

@Serializable
internal data class CollectorConfig(
    val sink: String? = null,
    val gistId: String? = null,
    val url: String? = null,
    val server: String = "https://ntfy.sh",
    val topic: String? = null,
    val enabledAgents: Set<String>? = null,
    val intervalSeconds: Long = 600,
    val hostLabel: String? = null,
) {
    init {
        require(intervalSeconds in 300..Int.MAX_VALUE)
        require(hostLabel == null || hostLabel.length <= 64)
    }

    fun coordinates(): SinkCoordinates? = when (sink) {
        "gist" -> SinkCoordinates.Gist(requireNotNull(gistId))
        "http" -> SinkCoordinates.Http(requireNotNull(url))
        "ntfy" -> SinkCoordinates.Ntfy(server, requireNotNull(topic))
        null -> null
        else -> throw IllegalArgumentException("Invalid snapshot sink")
    }
}

internal class ConfigStore(val directory: Path) {
    private val configFile = directory.resolve("config.json")
    fun read(): CollectorConfig = if (Files.exists(configFile)) {
        AqwJson.decodeFromString(Files.readString(configFile))
    } else CollectorConfig()

    fun write(config: CollectorConfig) = writePrivateFile(configFile, AqwJson.encodeToString(config).encodeToByteArray())
}

internal fun isMac() = System.getProperty("os.name").startsWith("Mac")

internal fun configDirectory(home: Path): Path = if (isMac()) {
    home.resolve("Library/Application Support/aqw-collector")
} else {
    (System.getenv("XDG_CONFIG_HOME")?.takeIf(String::isNotBlank)?.let(Path::of) ?: home.resolve(".config"))
        .resolve("aqw-collector")
}

internal fun writePrivateFile(file: Path, bytes: ByteArray) {
    Files.createDirectories(file.parent, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
    val temporary = Files.createTempFile(file.parent, ".aqw-", ".tmp",
        PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
    try {
        Files.write(temporary, bytes)
        Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } finally {
        Files.deleteIfExists(temporary)
    }
}
