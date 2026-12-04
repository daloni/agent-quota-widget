# macOS collector

## Install and set up

```sh
curl -fsSL https://raw.githubusercontent.com/daloni/agent-quota-widget/main/scripts/install-collector.sh | bash
```

The installer selects Apple Silicon or Intel, downloads the latest GitHub release, verifies its SHA-256 checksum, and installs the collector and its Java runtime in `~/.local/share/aqw-collector/`. It links `~/.local/bin/aqw-collector`. Add that directory to your PATH or use the full path to the command. Rerunning the installer switches to the verified new version and keeps your configuration. Set `AQW_VERSION=vX.Y.Z` on the installer to choose a release, or set `AQW_NO_SETUP=1` to install without prompts. When testing a local build, set `AQW_TARBALL` to the archive and place its `SHA256SUMS` next to it, or set `AQW_SHA256SUMS` to the manifest path.

With a terminal available, the installer starts `aqw-collector setup`. You can rerun it to keep a reachable destination and reuse the pairing key. It checks credentials, offers an independent Claude sign-in, configures Gist or ntfy, prints the QR code, publishes the first snapshot and installs the macOS LaunchAgent.

On Linux, the installer selects the universal release JAR and uses Java 21 from `JAVA_HOME` or PATH. To run the universal JAR manually, prefix commands with `java -jar aqw-collector-X.Y.Z.jar`. For local builds run `./gradlew :collector:shadowJar` and use `collector/build/libs/aqw-collector-all.jar`.

## Check sources manually

Run `aqw-collector doctor` in your Mac GUI session. When macOS prompts to let the `security` process read the Claude Code item, choose **Always Allow**. Claude Code can reset these Keychain permissions when it rewrites the item. Run `doctor` again to grant access if this happens. For an independent Claude session, use `aqw-collector login claude` and paste the authorization code at the hidden prompt.

The collector checks for its own Claude credentials before the Claude Code Keychain item and the Claude credential file. It reads the local Codex subscription credential file in read-only mode. If an access token expires, run the corresponding coding CLI and let it update its own credentials. API-key sessions have no ChatGPT subscription quota.

## Choose a sink

Run these subcommands with `aqw-collector`.

| Sink | Configure |
| --- | --- |
| GitHub Gist | `sink gist --create` or `sink gist --id GIST_ID`. Enter a classic personal access token with the Gist scope at the hidden prompt. Pair before the first publication. |
| HTTPS | `sink http --url https://example.com/quota.json`. Add `--authenticate` to enter a write token. The endpoint must accept PUT and serve the latest payload with GET. It can return ETags. |
| ntfy | `sink ntfy --topic YOUR_TOPIC`, optionally with `--server https://ntfy.example.com` and `--authenticate`. Pair before the first publication. |

Secret Gists are unlisted and readable by anyone who knows the ID. Public ntfy topics are readable by name. The collector therefore refuses to publish to a Gist or ntfy until you run `pair`, so snapshots on those sinks are always encrypted. Reader tokens, if needed, can be entered separately in the app.

## Pair an Android device

Run `pair` to print a terminal QR code and an `aqw://pair` link. Choose **Scan QR** on the pairing screen, paste the link there, or open it with Agent Quota on the phone. Confirm with **Save collector**. `pair --uri-only` skips the terminal QR. Keep the link and QR private. To replace the current encryption key, run `pair --rotate-key`, pair the phone again, and publish a new snapshot.

Run `once` to publish on demand. `once --dry-run` fetches quotas and prints a normalized snapshot. Use `run --interval 10m` for a foreground loop.

## Install the LaunchAgent

```sh
aqw-collector install-agent --interval 10m
```

The job runs in your logged-in user session using `~/Library/LaunchAgents/dev.daloni.aqw.collector.plist`. For an installed macOS bundle it points to the stable launcher, which finds the embedded runtime after upgrades. When run directly from a JAR, it copies the JAR into the install directory and records the absolute path of the Java executable. Run `install-agent` again if you upgrade from a manually installed JAR or move the Java installation it uses. The minimum interval is five minutes.

## Uninstall

Run `aqw-collector uninstall-agent` to stop only the scheduled job. To remove the job and installed files without sudo, run:

```sh
curl -fsSL https://raw.githubusercontent.com/daloni/agent-quota-widget/main/scripts/uninstall-collector.sh | bash
```

The uninstall script retains configuration and stored credentials.

## Troubleshoot

- **Keychain denied** · Run `doctor` while logged into the Mac GUI session and select **Always Allow**.
- **Borrowed token expired** · Open Claude Code or Codex on the Mac and reauthenticate if prompted.
- **Snapshot missing or stale** · Check `doctor`, then `~/Library/Logs/aqw-collector.log`. Verify that the LaunchAgent is loaded and that the sink is reachable.
- **Unable to decrypt** · Pair the phone again if the key changed. Run `once` to publish with the current key.
- **Rate limited** · The collector observes the service's retry time and carries forward the last available bars.

The Mac stores configuration in `~/Library/Application Support/aqw-collector/config.json` and secrets in its own Keychain service. The Linux fallback uses a private `0600` secrets file, which is weaker than Keychain storage.
