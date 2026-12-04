package dev.daloni.aqw.collector

import com.github.ajalt.clikt.core.*
import com.github.ajalt.clikt.parameters.options.*
import com.github.ajalt.clikt.parameters.arguments.argument
import dev.daloni.aqw.collector.config.*
import dev.daloni.aqw.collector.locators.locators
import dev.daloni.aqw.collector.secrets.*
import dev.daloni.aqw.http.*
import dev.daloni.aqw.model.*
import dev.daloni.aqw.provider.*
import dev.daloni.aqw.providers.BuiltInProviders
import dev.daloni.aqw.providers.claude.ClaudePkceLogin
import dev.daloni.aqw.snapshot.*
import dev.daloni.aqw.snapshot.gist.GistReader
import dev.daloni.aqw.snapshot.gist.GistSink
import dev.daloni.aqw.snapshot.http.HttpReader
import dev.daloni.aqw.snapshot.http.HttpSink
import dev.daloni.aqw.snapshot.ntfy.NtfyReader
import dev.daloni.aqw.snapshot.ntfy.NtfySink
import java.net.URI
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermissions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

fun main(args: Array<String>) {
    val runtime = CollectorRuntime()
    Root().subcommands(
        Once(runtime), Run(runtime), Doctor(runtime), Login(runtime), Pair(runtime),
        Sink().subcommands(Gist(runtime), Http(runtime), Ntfy(runtime)),
        Install(runtime), Uninstall(runtime), Setup(runtime),
    ).main(args)
    // OkHttp keeps non-daemon threads alive for idle connections; exit explicitly so one-shot commands return.
    kotlin.system.exitProcess(0)
}

private class Root : NoOpCliktCommand(name = "aqw-collector")
private class Sink : NoOpCliktCommand(name = "sink")

private class Once(private val runtime: CollectorRuntime) : CliktCommand(name = "once") {
    private val dryRun by option("--dry-run", help = "Print without publishing or saving a snapshot").flag()
    private val printSnapshot by option("--print", help = "Print the normalized snapshot").flag()

    override fun run() = safely {
        runtime.once(dryRun, dryRun || printSnapshot) { echo(it) }
    }
}

private class Run(private val runtime: CollectorRuntime) : CliktCommand(name = "run") {
    private val interval by option("--interval", help = "Collection cadence, for example 10m")

    override fun run() = safely {
        val seconds = parseInterval(interval, runtime.config.read().intervalSeconds)
        runBlocking {
            while (true) {
                try {
                    runtime.once(dryRun = false, print = false, interval = seconds) { echo(it) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    echo("Collection or publication failed.", err = true)
                }
                delay(seconds.seconds)
            }
        }
    }
}

private class Doctor(private val runtime: CollectorRuntime) : CliktCommand(name = "doctor") {
    override fun run() = safely {
        runtime.doctor { echo(it) }
    }
}

private class Login(private val runtime: CollectorRuntime) : CliktCommand(name = "login") {
    private val agent by argument()

    override fun run() = safely {
        if (agent != "claude") throw CliktError("Own sign-in is available for Claude.")
        loginClaude(runtime) { echo(it) }
    }
}

private fun loginClaude(runtime: CollectorRuntime, output: (String) -> Unit) {
    val login = ClaudePkceLogin(runtime.providerTransport)
    val session = login.begin()
    output("Open this URL in your browser and copy the authorization code.")
    output(session.authorizeUrl)
    val code = promptSecret("Paste the authorization code")
    runtime.exclusive {
        val credentials = runBlocking { login.exchange(session, code.reveal()) }
        runtime.secrets.putOwned("claude", credentials)
        runtime.resetQuota(AgentId.CLAUDE)
    }
    output("Saved independent Claude credentials.")
}

private class Pair(private val runtime: CollectorRuntime) : CliktCommand(name = "pair") {
    private val rotate by option("--rotate-key").flag()
    private val uriOnly by option("--uri-only").flag()

    override fun run() = safely {
        showPairing(runtime, rotate, uriOnly) { echo(it) }
    }
}

private fun showPairing(runtime: CollectorRuntime, rotate: Boolean, uriOnly: Boolean, output: (String) -> Unit) {
    val uri = runtime.exclusive { runtime.pairing(rotate) }.format()
    if (!uriOnly) output(terminalQr(uri))
    output(uri)
}

private class Gist(private val runtime: CollectorRuntime) : CliktCommand(name = "gist") {
    private val create by option("--create").flag()
    private val gistId by option("--id")

    override fun run() = safely {
        if (create == (gistId != null)) throw CliktError("Choose exactly one of --create or --id.")
        val token = runtime.secrets.get("sink:gist") ?: promptSecret("Gist classic personal access token")
        runtime.configureGist(gistId, token)
        echo("Gist configured.")
    }
}

private class Setup(private val runtime: CollectorRuntime) : CliktCommand(name = "setup") {
    override fun run() = safely {
        val console = System.console() ?: throw CliktError("Run setup in an interactive terminal.")
        fun prompt(message: String): String =
            console.readLine("%s ", message)?.trim()?.lowercase() ?: throw CliktError("Setup cancelled.")

        echo("Check Claude and Codex credentials")
        val sinkReachable = runtime.doctor { echo(it) }
        echo(if (runtime.codexFilePresent()) "Codex auth.json was found." else "Codex auth.json was not found. Run codex login on this computer to add Codex.")
        if (runtime.secrets.getOwned("claude") == null) {
            echo("An independent Claude login lets the collector refresh its own session.")
            if (prompt("Sign in with Claude now? [Y/n]") in setOf("", "y", "yes")) {
                loginClaude(runtime) { echo(it) }
            } else {
                echo("You can sign in later with aqw-collector login claude.")
            }
        }

        echo("GitHub Gist (recommended) relays encrypted quota snapshots between your computer and phone.")
        echo("ntfy also relays encrypted snapshots and can be used without an account.")
        when (chooseSetupSink(sinkReachable, ::prompt)) {
            SetupSink.KEEP -> echo("Keeping the current destination.")
            SetupSink.GIST -> {
                echo("Create a classic GitHub token with Gist scope: $GIST_TOKEN_URL")
                runtime.configureGist(null, promptSecret("Gist classic personal access token"))
                echo("Gist configured.")
            }
            SetupSink.NTFY -> {
                runtime.configureNtfy("https://ntfy.sh", "aqw-" + java.util.UUID.randomUUID(), null)
                echo("ntfy configured with a random topic.")
            }
        }

        echo("Install Agent Quota on Android. Open your phone camera or tap Scan QR in the app, then confirm the pairing link.")
        echo("Keep this QR code and link private.")
        showPairing(runtime, rotate = false, uriOnly = false) { echo(it) }

        echo("Publishing the first snapshot.")
        runtime.once(dryRun = false, print = false) { echo(it) }
        echo("Snapshot published.")
        if (isMac()) {
            val interval = runtime.config.read().intervalSeconds
            runtime.install(interval)
            echo("LaunchAgent installed. It publishes every ${interval.seconds} while you are logged in.")
        } else {
            echo("For periodic updates, run aqw-collector run --interval 10m.")
        }
        echo("On Android, save the pairing and add Agent Quota from your launcher’s widget picker.")
        echo("Commands: aqw-collector doctor, aqw-collector once, aqw-collector pair")
    }
}

internal const val GIST_TOKEN_URL = "https://github.com/settings/tokens/new?scopes=gist&description=aqw-collector"

internal enum class SetupSink { KEEP, GIST, NTFY }

internal fun chooseSetupSink(reachable: Boolean, prompt: (String) -> String): SetupSink {
    if (reachable && prompt("Keep the current destination? [Y/n]") in setOf("", "y", "yes")) {
        return SetupSink.KEEP
    }
    while (true) {
        when (prompt("Choose a destination [1 = GitHub Gist (default), 2 = ntfy]")) {
            "", "1", "gist" -> return SetupSink.GIST
            "2", "ntfy" -> return SetupSink.NTFY
        }
    }
}

private class Http(private val runtime: CollectorRuntime) : CliktCommand(name = "http") {
    private val url by option("--url").required()
    private val authenticate by option("--authenticate", help = "Prompt for a write token").flag()

    override fun run() = safely {
        SinkCoordinates.Http(url)
        val token = if (authenticate) promptSecret("HTTP write token") else null
        runtime.exclusive {
            runtime.setSinkToken("http", token)
            runtime.config.write(runtime.config.read().copy(sink = "http", url = url, gistId = null, topic = null))
        }
        echo("HTTP sink configured.")
    }
}

private class Ntfy(private val runtime: CollectorRuntime) : CliktCommand(name = "ntfy") {
    private val topic by option("--topic").required()
    private val server by option("--server").default("https://ntfy.sh")
    private val authenticate by option("--authenticate", help = "Prompt for a write token").flag()

    override fun run() = safely {
        val token = if (authenticate) promptSecret("ntfy write token") else null
        runtime.configureNtfy(server, topic, token)
        echo("ntfy sink configured. Pair the phone before publishing.")
    }
}

private class Install(private val runtime: CollectorRuntime) : CliktCommand(name = "install-agent") {
    private val interval by option("--interval")

    override fun run() = safely {
        runtime.install(parseInterval(interval, runtime.config.read().intervalSeconds))
        echo("LaunchAgent installed.")
    }
}

private class Uninstall(private val runtime: CollectorRuntime) : CliktCommand(name = "uninstall-agent") {
    override fun run() = safely {
        runtime.uninstall()
        echo("LaunchAgent removed.")
    }
}

internal fun parseInterval(value: String?, fallback: Long): Long {
    val seconds = value?.let {
        runCatching { Duration.parse(it).inWholeSeconds }
            .getOrElse { throw CliktError("Use a duration such as 10m.") }
    } ?: fallback
    if (seconds !in 300..Int.MAX_VALUE) throw CliktError("Interval must be at least five minutes and at most ${Int.MAX_VALUE} seconds.")
    return seconds
}

private fun promptSecret(label: String): Secret {
    val console = System.console() ?: throw CliktError("Run this command in an interactive terminal.")
    val input = console.readPassword("%s: ", label) ?: throw CliktError("Input cancelled.")
    return try {
        Secret(String(input).trim().also { if (it.isEmpty()) throw CliktError("Input is empty.") })
    } finally {
        input.fill('\u0000')
    }
}

private inline fun safely(block: () -> Unit) {
    try {
        block()
    } catch (error: CliktError) {
        throw error
    } catch (_: Exception) {
        throw CliktError("The operation failed. Check the collector configuration and run doctor for source status.")
    }
}

internal class CollectorRuntime(
    private val home: Path = Path.of(System.getProperty("user.home")),
    val config: ConfigStore = ConfigStore(configDirectory(home)),
    private val runner: ProcessRunner = SystemProcessRunner,
    val secrets: SecretStore = if (isMac()) MacKeychainSecretStore(runner) else FileSecretStore(config.directory.resolve("secrets.json")),
    private val registry: ProviderRegistry = BuiltInProviders.registry(),
    val providerTransport: HttpTransport = OkHttpTransport(defaultUserAgent = userAgent("collector")),
) {
    private val collector = Collector(registry, providerTransport, secrets, locators(home, System.getenv(), isMac(), runner))
    private val lastSnapshot = config.directory.resolve("last-snapshot.json")

    fun once(dryRun: Boolean, print: Boolean, interval: Long? = null, output: (String) -> Unit) = exclusive {
        val configured = config.read()
        val settings = interval?.let { configured.copy(intervalSeconds = it) } ?: configured
        val previous = readLastSnapshot()
        val snapshot = runBlocking {
            val target = if (dryRun) null else settings.coordinates() ?: throw CliktError("Configure a snapshot sink first.")
            val pairing = target?.let { storedPairing(it) }
            if (pairing == null && (target is SinkCoordinates.Gist || target is SinkCoordinates.Ntfy)) {
                throw CliktError("Run pair to enable encryption before publishing to a Gist or ntfy.")
            }
            val value = collector.collect(settings, previous)
            if (target != null) {
                writePrivateFile(lastSnapshot, SnapshotCodec.encode(value))
                collector.publish(value, sink(target), pairing)
            }
            value
        }
        if (print) output(Redactor.redact(SnapshotCodec.encode(snapshot).decodeToString()))
    }

    private fun readLastSnapshot(): QuotaSnapshot? = if (Files.exists(lastSnapshot)) {
        (SnapshotCodec.decode(Files.readAllBytes(lastSnapshot)) as? DecodeResult.Plain)?.snapshot
    } else null

    fun resetQuota(id: AgentId) {
        val snapshot = readLastSnapshot() ?: return
        writePrivateFile(lastSnapshot, SnapshotCodec.encode(snapshot.copy(
            agents = snapshot.agents.filterNot { it.agentId == id },
        )))
    }

    fun doctor(output: (String) -> Unit): Boolean {
        val now = Clock.System.now()
        registry.all.forEach { provider ->
            val location = runCatching { collector.locate(provider.id) }.getOrNull()
            val credentials = location?.credentials
            val result = when {
                location?.errorCode == "keychain_denied" -> "Keychain access denied. Run doctor in a GUI session and select Always Allow."
                credentials == null -> "credentials missing"
                credentials.extras["auth_mode"] == "api_key" -> "file present, API-key mode"
                credentials.expiresAt == null -> "${location.source} present, expiry unknown"
                checkNotNull(credentials.expiresAt) <= now -> "${location.source} present, expired"
                else -> "${location.source} present, expires in ${checkNotNull(credentials.expiresAt) - now}"
            }
            output("${provider.displayName}: $result")
        }

        val target = config.read().coordinates()
        val reachable = target != null && isSinkReachable(target)
        output(when {
            target == null -> "Sink: unconfigured"
            reachable -> "Sink: reachable"
            else -> "Sink: read failed"
        })
        return reachable
    }

    fun codexFilePresent(): Boolean {
        val directory = System.getenv("CODEX_HOME")?.takeIf(String::isNotBlank)?.let(Path::of) ?: home.resolve(".codex")
        return Files.isRegularFile(directory.resolve("auth.json"))
    }

    private fun isSinkReachable(target: SinkCoordinates): Boolean = runCatching {
        if (target is SinkCoordinates.Gist && secrets.get("sink:gist") == null) return false
        runBlocking { reader(target).read(null) }
    }.isSuccess

    fun configureGist(gistId: String?, token: Secret) = exclusive {
        val id = gistId ?: runBlocking {
            GistSink(transport(SinkCoordinates.Gist("0")), token).create("{}".encodeToByteArray())
        }
        SinkCoordinates.Gist(id)
        setSinkToken("gist", token)
        config.write(config.read().copy(sink = "gist", gistId = id, url = null, topic = null))
    }

    fun configureNtfy(server: String, topic: String, token: Secret?) = exclusive {
        SinkCoordinates.Ntfy(server, topic)
        setSinkToken("ntfy", token)
        config.write(config.read().copy(sink = "ntfy", server = server, topic = topic, gistId = null, url = null))
    }

    fun pairing(rotate: Boolean): PairingUri {
        val target = config.read().coordinates() ?: throw CliktError("Configure a snapshot sink first.")
        if (!rotate) storedPairing(target)?.let { return it }
        val key = Secret(SnapshotCrypto.encodeKey(SnapshotCrypto.newKey()))
        val kid = "k" + java.util.UUID.randomUUID().toString().take(12)
        secrets.put("pairing", Secret("$kid:${key.reveal()}"))
        return PairingUri(target, key, kid)
    }

    private fun storedPairing(target: SinkCoordinates): PairingUri? {
        val text = secrets.get("pairing")?.reveal() ?: return null
        val (kid, key) = text.split(':', limit = 2)
        return PairingUri(target, Secret(key), kid)
    }

    fun setSinkToken(sink: String, token: Secret?) {
        val account = "sink:$sink"
        if (token == null) secrets.delete(account) else secrets.put(account, token)
    }

    fun transport(target: SinkCoordinates): HttpTransport {
        val hosts = when (target) {
            is SinkCoordinates.Gist -> setOf("api.github.com", "gist.githubusercontent.com")
            is SinkCoordinates.Http -> setOf(URI(target.url).host)
            is SinkCoordinates.Ntfy -> setOf(URI(target.server).host)
        }
        return OkHttpTransport(HostAllowList(hosts), userAgent("collector"))
    }

    private fun sink(target: SinkCoordinates): SnapshotSink {
        val http = transport(target)
        return when (target) {
            is SinkCoordinates.Gist -> GistSink(http, checkNotNull(secrets.get("sink:gist")), target.id)
            is SinkCoordinates.Http -> HttpSink(http, target.url, secrets.get("sink:http"))
            is SinkCoordinates.Ntfy -> NtfySink(http, target.topic, target.server, secrets.get("sink:ntfy"))
        }
    }

    private fun reader(target: SinkCoordinates): SnapshotReader {
        val http = transport(target)
        return when (target) {
            is SinkCoordinates.Gist -> GistReader(http, target.id, secrets.get("sink:gist"))
            is SinkCoordinates.Http -> HttpReader(http, target.url)
            is SinkCoordinates.Ntfy -> NtfyReader(http, target.topic, target.server, secrets.get("sink:ntfy"))
        }
    }

    fun <T> exclusive(block: () -> T): T {
        Files.createDirectories(config.directory, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
        FileChannel.open(config.directory.resolve(".lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE).use { channel ->
            val lock = channel.tryLock() ?: throw CliktError("Another collector command is running.")
            lock.use { return block() }
        }
    }

    private val plist get() = home.resolve("Library/LaunchAgents/$LAUNCH_AGENT_LABEL.plist")

    fun install(seconds: Long) {
        require(isMac())
        val source = Path.of(CollectorRuntime::class.java.protectionDomain.codeSource.location.toURI())
        require(Files.isRegularFile(source))
        val installRoot = home.resolve(".local/share/aqw-collector")
        val current = installRoot.resolve("current")
        val launcher = current.resolve("bin/aqw-collector")
        val installedJar = current.resolve("lib/aqw-collector.jar")
        val useLauncher = Files.isExecutable(launcher) && Files.exists(installedJar) && Files.isSameFile(source, installedJar)
        val jar = installRoot.resolve("aqw-collector.jar")
        val java = Path.of(System.getProperty("java.home"), "bin", "java")
        val log = home.resolve("Library/Logs/aqw-collector.log")

        val domain = launchDomain()
        exclusive {
            if (config.read().coordinates() == null) throw CliktError("Configure a snapshot sink first.")
            runner.run(listOf("/bin/launchctl", "bootout", "$domain/$LAUNCH_AGENT_LABEL"))
            Files.createDirectories(jar.parent)
            Files.createDirectories(log.parent)
            val contents = if (useLauncher) {
                launchAgentPlist(listOf(launcher.toString(), "once"), log, seconds)
            } else {
                if (!Files.exists(jar) || !Files.isSameFile(source, jar)) {
                    Files.copy(source, jar, StandardCopyOption.REPLACE_EXISTING)
                }
                launchAgentPlist(java, jar, log, seconds)
            }
            writePrivateFile(plist, contents.encodeToByteArray())
            config.write(config.read().copy(intervalSeconds = seconds))
        }
        check(runner.run(listOf("/bin/launchctl", "bootstrap", domain, plist.toString())).code == 0)
    }

    fun uninstall() {
        require(isMac())
        val domain = launchDomain()
        val target = "$domain/$LAUNCH_AGENT_LABEL"
        exclusive {
            val result = runner.run(listOf("/bin/launchctl", "bootout", target))
            if (result.code != 0 && runner.run(listOf("/bin/launchctl", "print", target)).code == 0) {
                throw CliktError("Could not stop the LaunchAgent.")
            }
            Files.deleteIfExists(plist)
        }
    }

    private fun launchDomain(): String {
        val uid = runner.run(listOf("/usr/bin/id", "-u")).output?.reveal()?.toIntOrNull()
        return "gui/${checkNotNull(uid)}"
    }
}
