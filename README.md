# Agent Quota Widget

[![Build](https://github.com/daloni/agent-quota-widget/actions/workflows/ci.yml/badge.svg)](https://github.com/daloni/agent-quota-widget/actions/workflows/ci.yml)
[![Latest release](https://img.shields.io/github/v/release/daloni/agent-quota-widget)](https://github.com/daloni/agent-quota-widget/releases/latest)
[Leer en español](README.es.md)

See your Claude Code and OpenAI Codex subscription quotas on your Android home screen. The widget shows how much you have left, when each window resets, and model-specific limits when available. Resize it to show more windows.

## Quick start

1. **Install the Android app.** On Android 8.0 or later, download and open the APK from [GitHub Releases](https://github.com/daloni/agent-quota-widget/releases/latest). If Android asks, allow installs from the app that opened the APK. For automatic updates from GitHub Releases, add the [repository](https://github.com/daloni/agent-quota-widget) to [Obtainium](https://obtainium.imranr.dev/).
2. **Set up the Mac collector.** In Terminal, run the installer. It includes Java for Apple Silicon and Intel Macs and starts `aqw-collector setup`. The assistant checks your credentials, guides you through choosing a destination, shows a pairing QR code, publishes the first snapshot and schedules updates every 10 minutes while you are logged in.

   ```sh
   curl -fsSL https://raw.githubusercontent.com/daloni/agent-quota-widget/main/scripts/install-collector.sh | bash
   ```

   **Why a GitHub token?** The Mac and the phone never talk to each other directly. By default the collector uploads an encrypted snapshot to a secret Gist in your GitHub account, and the phone downloads it from there. `setup` opens a link that pre-selects only the `gist` scope ([create token](https://github.com/settings/tokens/new?scopes=gist&description=aqw-collector)); paste it at the hidden prompt. The token stays in your Mac's Keychain. If you prefer not to use GitHub, choose **ntfy** in `setup` (no account needed).

3. **Pair and add the widget.** Open Agent Quota and choose **Connect to your Mac (recommended)** → **Scan QR**. You can also paste the `aqw://pair` link that `setup` prints. Tap **Save collector**, then **Add widget** if available. Otherwise, touch and hold your home screen, open **Widgets**, and add **Agent Quota**.

## Direct mode (no Mac)

Choose **Direct mode (no Mac)** and select an agent. For Claude, use **Sign in with Claude** or import supported credential JSON. For Codex, import your ChatGPT subscription credentials or enter the access token and optional account ID. The default read-only mode uses the Codex access token until it expires. Choose **Take ownership** only for independent credentials reserved for the phone. Rotating a copied refresh token can invalidate the original CLI login. Save your changes and add the widget from your launcher.

## Privacy and security

- In collector mode, the Mac publishes quota percentages, reset times and related status metadata. Agent tokens are used from the Mac to authenticate with their providers. The app and snapshot destination never receive them. A Gist write token stays on the Mac and is sent only to GitHub.
- Gist and ntfy require AES-256-GCM encrypted snapshots. A secret Gist is unlisted and anyone with its ID can retrieve the ciphertext. Keep the pairing QR and link private because they contain the decryption key.
- In direct mode, Android stores credentials encrypted with a key protected by Android Keystore.
- This independent project uses unofficial consumer APIs that can change or stop working. It is unaffiliated with Anthropic and OpenAI.

## Troubleshooting

- **QR scanner unavailable** · Paste the pairing link in the app. In the Mac terminal, `aqw-collector pair --uri-only` prints it again.
- **Missing or stale quotas** · Run `aqw-collector doctor`, then `aqw-collector once`. Open the relevant coding CLI to renew borrowed credentials. For Claude, `aqw-collector login claude` gives the collector an independent session.
- **Collector command not found** · Add `~/.local/bin` to your PATH or run `~/.local/bin/aqw-collector` directly.
- See the [collector guide](docs/COLLECTOR.md) for other destinations, logs and removal.

## Development

Use Java 21, Android SDK Platform 36 and Build Tools 36.0.0. Set `ANDROID_HOME` or put `sdk.dir` in your local `local.properties`.

```sh
./gradlew build :app:assembleDebug :app:assembleRelease :collector:shadowJar
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

See the [new agent checklist](docs/ARCHITECTURE.md#51-how-to-add-a-new-agent-checklist), [contribution guide](CONTRIBUTING.md) and [release guide](docs/RELEASING.md).

[MIT license](LICENSE)
