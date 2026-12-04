package dev.daloni.aqw.collector

import java.nio.file.Path

internal const val LAUNCH_AGENT_LABEL = "dev.daloni.aqw.collector"

internal fun launchAgentPlist(java: Path, jar: Path, log: Path, intervalSeconds: Long): String =
    launchAgentPlist(listOf(java.toString(), "-jar", jar.toString(), "once"), log, intervalSeconds)

internal fun launchAgentPlist(arguments: List<String>, log: Path, intervalSeconds: Long): String {
    require(intervalSeconds in 300..Int.MAX_VALUE)
    return """
        <?xml version="1.0" encoding="UTF-8"?>
        <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
        <plist version="1.0"><dict>
          <key>Label</key><string>$LAUNCH_AGENT_LABEL</string>
          <key>ProgramArguments</key><array>
            ${arguments.joinToString("") { "<string>${xml(it)}</string>" }}
          </array>
          <key>StartInterval</key><integer>$intervalSeconds</integer>
          <key>RunAtLoad</key><true/>
          <key>StandardOutPath</key><string>${xml(log.toString())}</string>
          <key>StandardErrorPath</key><string>${xml(log.toString())}</string>
          <key>ProcessType</key><string>Background</string>
        </dict></plist>
    """.trimIndent() + "\n"
}

private fun xml(value: String) =
    value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")
