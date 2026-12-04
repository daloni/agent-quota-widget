# Publishing a release

From a clean checkout of `main` with the release changes on GitHub, create and push a tag. Use three numeric components with minor and patch in 0–99. Android requires increasing version codes for updates. The workflow calculates `major * 10000 + minor * 100 + patch`.

```sh
git tag -a vX.Y.Z -m "Release vX.Y.Z"
git push origin vX.Y.Z
```

The [Release workflow](../.github/workflows/release.yml) checks out the tag, builds and verifies the signed APK, builds Apple Silicon and Intel collector archives on `macos-15` and `macos-15-intel`, and attaches those files, the Java 21 JAR and `SHA256SUMS` to a GitHub Release with generated notes. Each archive contains the collector, launcher and a minimal Java runtime. To retry before a release has been created, rerun the workflow or dispatch it manually with the existing tag.

## Signing secrets

| GitHub Actions secret | Value |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | Base64-encoded PKCS12 signing keystore |
| `ANDROID_KEYSTORE_PASSWORD` | PKCS12 password |
| `ANDROID_KEY_ALIAS` | Signing alias `aqw` |
| `ANDROID_KEY_PASSWORD` | Private-key password |

The signing keystore lives outside Git at `~/.local/share/aqw-release/release.jks` and its password is in macOS Keychain under service `aqw-release-keystore`. Back up the keystore and recovery credentials securely in a separate location. Losing the signing key prevents publishing updates compatible with installed APKs. Keep both the keystore and passwords out of Git.

Local release builds are unsigned by default. To sign locally, supply `AQW_KEYSTORE_FILE`, `AQW_KEYSTORE_PASSWORD`, `AQW_KEY_ALIAS` and `AQW_KEY_PASSWORD` as environment variables or private Gradle properties. Supply `AQW_VERSION=X.Y.Z` to reproduce the release version metadata.
