# Agent Quota Widget

An Android home-screen widget for Claude Code and OpenAI Codex subscription usage. See the short and weekly windows, model-specific limits when available, and when each window resets.

**Screenshots** · Android home-screen widget and settings previews are pending.

## Install on Android

Requires Android 8.0 (API 26) or later. Download the APK from [GitHub Releases](https://github.com/daloni/agent-quota-widget/releases) once a release is available. To install a local debug build with Android SDK Platform Tools:

```sh
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Open **Agent Quota** to configure your source. On the home screen, open your launcher's widget picker and add **Agent Quota**. The widget shows more windows as you resize it. Refresh from the app or the widget. Android normally schedules a refresh about every 15 minutes while connected.

## Direct mode

1. Open an agent's setup screen. For Claude, select **Sign in with Claude** and paste the authorization code from your browser. You can also paste supported credential JSON or enter credentials individually.
2. For Codex, paste your ChatGPT subscription credential JSON or enter the access token and optional account ID. The default read-only mode uses the access token until it expires. Choose **Take ownership** only for independent credentials reserved for the phone. Rotating a copied refresh token can invalidate the original CLI login.
3. Save and refresh. Direct credentials are encrypted on Android using Tink and Android Keystore.

## Mac collector mode

1. Build or download `aqw-collector-all.jar`. Use Java 21 and run `doctor` in your Mac terminal to check the local sources. If macOS prompts for Keychain access, choose **Always Allow**.
2. Configure a Gist using `sink gist --create`, then run `pair` to generate an encrypted pairing link. In the app, select **Pair Mac collector** and paste the link.
3. Run `install-agent --interval 10m` to publish on a schedule while logged in. Use the per-agent setup to mix collector and direct modes.

Commands, HTTP and ntfy setup, key rotation, and troubleshooting are in the [collector guide](docs/COLLECTOR.md). The collector leaves borrowed credentials in their original stores and publishes quota data. Keep pairing links private because they contain an encryption key.

## Development

Use Java 21, Android SDK Platform 36, and Android Build Tools 36.0.0. Set the SDK location with `ANDROID_HOME` or `sdk.dir` in the ignored `local.properties`.

```sh
./gradlew build :collector:shadowJar
```

To add an agent, implement the provider contract and register it in `BuiltInProviders.all`. See the [provider checklist](docs/ARCHITECTURE.md#51-how-to-add-a-new-agent-checklist) and [contribution guide](CONTRIBUTING.md).

## Unofficial APIs

This independent project uses undocumented consumer endpoints. Providers can change or restrict them at any time. It is not affiliated with Anthropic or OpenAI.

[MIT license](LICENSE)
