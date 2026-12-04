package dev.daloni.aqw.collector

import dev.daloni.aqw.provider.Secret
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

internal class ProcessResult(val code: Int, val output: Secret?, val denied: Boolean = false)

internal fun interface ProcessRunner {
    fun run(args: List<String>): ProcessResult
}

internal object SystemProcessRunner : ProcessRunner {
    override fun run(args: List<String>): ProcessResult {
        val process = ProcessBuilder(args).start()
        var output: Secret? = null
        var denied = false
        process.outputStream.close()
        val stdout = thread(isDaemon = true) {
            output = runCatching { process.inputStream.bufferedReader().use { Secret(it.readText().trimEnd()) } }.getOrNull()
        }
        val stderr = thread(isDaemon = true) {
            denied = runCatching {
                process.errorStream.bufferedReader().useLines { lines ->
                    lines.any { it.contains("User interaction is not allowed", ignoreCase = true) }
                }
            }.getOrDefault(false)
        }
        try {
            if (!process.waitFor(10, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                return ProcessResult(128, null, denied = true)
            }
            stdout.join(1_000)
            stderr.join(1_000)
            val exit = process.exitValue()
            return ProcessResult(exit, if (exit == 0) output else null, denied || exit in setOf(36, 51, 128))
        } finally {
            if (process.isAlive) process.destroyForcibly()
        }
    }
}
