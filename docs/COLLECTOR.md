# macOS collector

## Install and check sources

Install Java 21. Download the collector JAR from a release once published, or run `./gradlew :collector:shadowJar` from the repository. The commands below assume the locally built JAR.

```sh
java -jar collector/build/libs/aqw-collector-all.jar --help
java -jar collector/build/libs/aqw-collector-all.jar doctor
```

Run `doctor` interactively in your Mac GUI session. When macOS prompts to let the `security` process read the Claude Code item, choose **Always Allow**. Claude Code can reset those Keychain permissions when it rewrites the item. Run `doctor` again to grant access if this happens. For an independent Claude session, use `login claude` and paste the authorization code when prompted.

The collector checks for its own Claude credentials before the Claude Code Keychain item and the Claude credential file. It reads the local Codex subscription credential file in read-only mode. If an access token expires, run the corresponding coding CLI and let it update its own credentials. API-key sessions have no ChatGPT subscription quota.

## Choose a sink

Prefix these commands with `java -jar collector/build/libs/aqw-collector-all.jar`.

| Sink | Configure |
| --- | --- |
| GitHub Gist | `sink gist --create` or `sink gist --id GIST_ID`. Enter a classic personal access token with the Gist scope at the hidden prompt. Pair before the first publication. |
| HTTPS | `sink http --url https://example.com/quota.json`. Add `--authenticate` to enter a write token. The endpoint must accept PUT and serve the latest payload with GET. It can return ETags. |
| ntfy | `sink ntfy --topic YOUR_TOPIC`, optionally with `--server https://ntfy.example.com` and `--authenticate`. Pair before the first publication. |

Secret Gists are unlisted and readable by anyone who knows the ID. Public ntfy topics are readable by name. The collector therefore refuses to publish to a Gist or ntfy until you run `pair`, so snapshots on those sinks are always encrypted. Reader tokens, if needed, can be entered separately in the app.

## Pair an Android device

Run `pair` to print a terminal QR code and an `aqw://pair` link. Paste the link into **Pair Mac collector** or open it with Agent Quota on the phone. `pair --uri-only` skips the terminal QR. Keep the link and QR private. To replace the current encryption key, run `pair --rotate-key`, pair the phone again, and publish a new snapshot.

Run `once` to publish on demand. `once --dry-run` fetches quotas and prints a normalized snapshot. Use `run --interval 10m` for a foreground loop.

## Install the LaunchAgent

```sh
java -jar collector/build/libs/aqw-collector-all.jar install-agent --interval 10m
```

The installer copies the JAR to `~/.local/share/aqw-collector/aqw-collector.jar` and registers `~/Library/LaunchAgents/dev.daloni.aqw.collector.plist` in your user session. It records the absolute path of the running Java installation. The minimum interval is five minutes. Run the same command after upgrading the JAR or moving Java. To remove the job, run `uninstall-agent`.

## Troubleshoot

- **Keychain denied** · Run `doctor` while logged into the Mac GUI session and select **Always Allow**.
- **Borrowed token expired** · Open Claude Code or Codex on the Mac and reauthenticate if prompted.
- **Snapshot missing or stale** · Check `doctor`, then `~/Library/Logs/aqw-collector.log`. Verify that the LaunchAgent is loaded and that the sink is reachable.
- **Unable to decrypt** · Pair the phone again if the key changed. Run `once` to publish with the current key.
- **Rate limited** · The collector observes the service's retry time and carries forward the last available bars.

The Mac stores configuration in `~/Library/Application Support/aqw-collector/config.json` and secrets in its own Keychain service. The Linux fallback uses a private `0600` secrets file, which is weaker than Keychain storage.
