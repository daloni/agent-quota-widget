# Implementation plan

Audience: an implementing agent with **no other context**. Read
[ARCHITECTURE.md](ARCHITECTURE.md) (contracts, model, security) and
[PROVIDERS.md](PROVIDERS.md) (endpoints, JSON shapes, mappings) first; this file says *what to
build, in which order, with which versions, and how to verify it*.

Ground rules for the implementer:

- Repo: `agent-quota-widget` (git, branch `main`, MIT, public as
  `daloni/agent-quota-widget`). Base package: **`dev.daloni.aqw`**.
- Never read, print, commit or put in fixtures any real credential. Fixtures are hand-written
  and fake. Never run the collector against real credentials in automated tests.
- Every phase ends green: `./gradlew build` (includes unit tests + lint for Android modules)
  must pass before moving on. Commit per phase with Conventional Commits
  (`feat(providers): ...`), no co-author/attribution lines.
- Kotlin style: official (`kotlin.code.style=official`), explicit API mode **not** required.

## 0. Versions (pinned, all stable and ≥ 2 weeks old on 2026-12-04)

| Component | Version | Notes |
|---|---|---|
| JDK (to run Gradle) | Temurin **21** | AGP 9.5 needs ≥ 17. Bytecode target for all modules: **17**. |
| Gradle wrapper | **9.9.0** | AGP 9.5 minimum is 9.6.0. |
| Android Gradle Plugin | **9.5.1** | Max supported API 37; build-tools 36.0.0 default (installed). AGP 9 has **built-in Kotlin**: do **not** apply `org.jetbrains.kotlin.android`. |
| Kotlin (KGP, compose & serialization compiler plugins) | **2.4.21** | |
| compileSdk / targetSdk / minSdk | **36 / 36 / 26** | `platforms;android-36` is installed. |
| Compose BOM | **2026.11.01** | |
| androidx.activity:activity-compose | 1.13.0 | |
| androidx.core:core-ktx | 1.18.0 | |
| androidx.lifecycle (runtime-compose, viewmodel-compose) | 2.10.0 | |
| androidx.glance:glance-appwidget / glance-material3 | **1.2.0** | |
| androidx.work:work-runtime-ktx | **2.12.0** | |
| androidx.datastore:datastore (+ -preferences) | 1.3.0 | |
| com.google.crypto.tink:tink-android | 1.24.0 | replaces deprecated security-crypto |
| org.jetbrains.kotlinx:kotlinx-serialization-json | 1.13.0 | requires Kotlin ≥ 2.4.10 ✔ |
| org.jetbrains.kotlinx:kotlinx-coroutines-core / -android / -test | 1.11.0 | |
| com.squareup.okhttp3:okhttp / mockwebserver3 | 5.5.1 | `mockwebserver3` only for `:core:http`/`:core:snapshot` tests |
| com.github.ajalt.clikt:clikt | 5.2.1 | collector CLI |
| io.github.g0dkar:qrcode-kotlin | 4.5.0 | collector `pair` QR (optional phase) |
| com.gradleup.shadow (plugin) | 9.6.1 | collector fat jar |
| junit:junit | 4.13.2 | JUnit 4 everywhere (works for JVM + Android unit tests) |
| org.jetbrains.kotlin:kotlin-test-junit | = Kotlin | |

If any version fails to resolve, use the closest *older* stable patch and note it in the
commit message — do not jump to alpha/beta/rc.

Implementation compatibility for compileSdk 36: Compose BOM 2026.06.01 replaces
2026.11.01 (Compose 1.13 requires API 37.1; the later 2026.08/09 BOMs require API 37).
OkHttp and MockWebServer 5.4.0 replace 5.5.1 (OkHttp Android 5.5.x requires API 37).
The SDK levels remain 36 / 36 / 26.

## Phase 0 — Machine setup & empty Gradle skeleton

Machine state today: Android SDK at `~/Library/Android/sdk` with `platforms/android-36`,
`build-tools/35.0.0, 36.0.0`, `platform-tools`, `ndk`, `cmake`; **no JDK**, **no
cmdline-tools**, no emulator images.

```bash
# 1. JDK 21
brew install --cask temurin@21
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"   # also add to ~/.zshrc
java -version                                         # must print 21.x

# 2. Gradle only to bootstrap the wrapper (afterwards always use ./gradlew)
brew install gradle
cd agent-quota-widget
gradle wrapper --gradle-version 9.9.0 --distribution-type bin
./gradlew --version

# 3. SDK location (local.properties is git-ignored)
echo "sdk.dir=$HOME/Library/Android/sdk" > local.properties

# 4. (optional, for running on a device/emulator) Android cmdline-tools
brew install --cask android-commandlinetools   # or Android Studio
sdkmanager --sdk_root="$HOME/Library/Android/sdk" --licenses
```

Files to create:

```
.gitignore                      # .gradle/, build/, local.properties, .idea/, *.iml, .DS_Store, captures/, .kotlin/
.gitattributes                  # * text=auto ; *.bat eol=crlf ; gradlew eol=lf
.editorconfig                   # kotlin official, 4 spaces, max_line_length=120
LICENSE                         # MIT, "Copyright (c) 2026 daloni"
README.md                       # what it is, unofficial-API disclaimer, quickstart for both modes, links to docs/
gradle.properties
settings.gradle.kts
build.gradle.kts                # root: plugins { ... apply false }
gradle/libs.versions.toml
gradle/wrapper/*                # generated
gradlew, gradlew.bat            # generated
build-logic/settings.gradle.kts
build-logic/convention/build.gradle.kts
build-logic/convention/src/main/kotlin/aqw.jvm.library.gradle.kts
build-logic/convention/src/main/kotlin/aqw.android.library.gradle.kts
build-logic/convention/src/main/kotlin/aqw.android.application.gradle.kts
.github/workflows/ci.yml        # ubuntu-latest, temurin 21, android-actions/setup-android, ./gradlew build
```

`gradle.properties`:
```properties
org.gradle.jvmargs=-Xmx4g -Dfile.encoding=UTF-8
org.gradle.parallel=true
org.gradle.caching=true
org.gradle.configuration-cache=true
android.useAndroidX=true
android.nonTransitiveRClass=true
kotlin.code.style=official
```

`gradle/libs.versions.toml` (complete):
```toml
[versions]
agp = "9.5.1"
kotlin = "2.4.21"
composeBom = "2026.11.01"
activityCompose = "1.13.0"
coreKtx = "1.18.0"
lifecycle = "2.10.0"
glance = "1.2.0"
work = "2.12.0"
datastore = "1.3.0"
tink = "1.24.0"
serialization = "1.13.0"
coroutines = "1.11.0"
okhttp = "5.5.1"
clikt = "5.2.1"
qrcode = "4.5.0"
shadow = "9.6.1"
junit = "4.13.2"

[libraries]
androidx-core-ktx = { module = "androidx.core:core-ktx", version.ref = "coreKtx" }
androidx-activity-compose = { module = "androidx.activity:activity-compose", version.ref = "activityCompose" }
androidx-lifecycle-runtime-compose = { module = "androidx.lifecycle:lifecycle-runtime-compose", version.ref = "lifecycle" }
androidx-lifecycle-viewmodel-compose = { module = "androidx.lifecycle:lifecycle-viewmodel-compose", version.ref = "lifecycle" }
compose-bom = { module = "androidx.compose:compose-bom", version.ref = "composeBom" }
compose-ui = { module = "androidx.compose.ui:ui" }
compose-ui-tooling-preview = { module = "androidx.compose.ui:ui-tooling-preview" }
compose-ui-tooling = { module = "androidx.compose.ui:ui-tooling" }
compose-material3 = { module = "androidx.compose.material3:material3" }
compose-material-icons = { module = "androidx.compose.material:material-icons-extended" }
glance-appwidget = { module = "androidx.glance:glance-appwidget", version.ref = "glance" }
glance-material3 = { module = "androidx.glance:glance-material3", version.ref = "glance" }
work-runtime-ktx = { module = "androidx.work:work-runtime-ktx", version.ref = "work" }
work-testing = { module = "androidx.work:work-testing", version.ref = "work" }
datastore = { module = "androidx.datastore:datastore", version.ref = "datastore" }
datastore-preferences = { module = "androidx.datastore:datastore-preferences", version.ref = "datastore" }
tink-android = { module = "com.google.crypto.tink:tink-android", version.ref = "tink" }
kotlinx-serialization-json = { module = "org.jetbrains.kotlinx:kotlinx-serialization-json", version.ref = "serialization" }
kotlinx-coroutines-core = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-core", version.ref = "coroutines" }
kotlinx-coroutines-android = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-android", version.ref = "coroutines" }
kotlinx-coroutines-test = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-test", version.ref = "coroutines" }
okhttp = { module = "com.squareup.okhttp3:okhttp", version.ref = "okhttp" }
okhttp-mockwebserver3 = { module = "com.squareup.okhttp3:mockwebserver3", version.ref = "okhttp" }
clikt = { module = "com.github.ajalt.clikt:clikt", version.ref = "clikt" }
qrcode = { module = "io.github.g0dkar:qrcode-kotlin", version.ref = "qrcode" }
junit = { module = "junit:junit", version.ref = "junit" }
kotlin-test-junit = { module = "org.jetbrains.kotlin:kotlin-test-junit", version.ref = "kotlin" }
# for build-logic
android-gradle-plugin = { module = "com.android.tools.build:gradle", version.ref = "agp" }
kotlin-gradle-plugin = { module = "org.jetbrains.kotlin:kotlin-gradle-plugin", version.ref = "kotlin" }
compose-compiler-gradle-plugin = { module = "org.jetbrains.kotlin:compose-compiler-gradle-plugin", version.ref = "kotlin" }
serialization-gradle-plugin = { module = "org.jetbrains.kotlin:kotlin-serialization", version.ref = "kotlin" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
android-library = { id = "com.android.library", version.ref = "agp" }
kotlin-jvm = { id = "org.jetbrains.kotlin.jvm", version.ref = "kotlin" }
kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
kotlin-serialization = { id = "org.jetbrains.kotlin.plugin.serialization", version.ref = "kotlin" }
shadow = { id = "com.gradleup.shadow", version.ref = "shadow" }
```

`settings.gradle.kts`:
```kotlin
pluginManagement {
    includeBuild("build-logic")
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "agent-quota-widget"
include(
    ":core:model", ":core:provider-api", ":core:http", ":core:snapshot",
    ":providers:claude", ":providers:codex", ":providers:bundle",
    ":datasource:direct", ":datasource:remote",
    ":widget", ":app", ":collector",
)
```

Convention plugins (precompiled script plugins in `build-logic/convention`, which depends on
the AGP/KGP/compose/serialization plugin artifacts from the catalog — access the catalog in
build-logic via `versionCatalogs { create("libs") { from(files("../gradle/libs.versions.toml")) } }`
in `build-logic/settings.gradle.kts`):

- `aqw.jvm.library`: `org.jetbrains.kotlin.jvm`; `kotlin { jvmToolchain(21); compilerOptions { jvmTarget = JVM_17 } }`
  plus `java { sourceCompatibility = 17; targetCompatibility = 17 }`;
  test deps `kotlin-test-junit`, `junit`, `kotlinx-coroutines-test`.
- `aqw.android.library`: `com.android.library` (built-in Kotlin — no kotlin-android plugin);
  `compileSdk = 36`, `minSdk = 26`, `compileOptions` Java 17,
  `kotlin { compilerOptions { jvmTarget = JVM_17 } }`, `testOptions.unitTests.isReturnDefaultValues = true`.
- `aqw.android.application`: `com.android.application`, same SDK levels, `targetSdk = 36`.

> Built-in Kotlin note (AGP 9): if Gradle reports a conflict between AGP's bundled KGP and
> 2.4.21, keep `kotlin-gradle-plugin` 2.4.21 on the build-logic classpath (it then wins). Do
> **not** add `android.builtInKotlin=false` unless built-in Kotlin is truly broken; if you
> must, apply `org.jetbrains.kotlin.android` in the Android convention plugins and document it.

Acceptance (Phase 0):
- `./gradlew --version` shows Gradle 9.9.0 on JVM 21.
- `./gradlew help` and `./gradlew projects` succeed (modules may be empty placeholders with
  just a `build.gradle.kts`).
- CI workflow file present (it will be green once Phase 1 has code).

## Phase 1 — `:core:model` and `:core:provider-api`

Files:
```
core/model/build.gradle.kts                               # aqw.jvm.library + kotlin-serialization; api(kotlinx-serialization-json)
core/model/src/main/kotlin/dev/daloni/aqw/model/AgentId.kt
core/model/src/main/kotlin/dev/daloni/aqw/model/QuotaSnapshot.kt   # QuotaSnapshot, SnapshotSource, SourceKind
core/model/src/main/kotlin/dev/daloni/aqw/model/AgentQuota.kt      # AgentQuota, AccountLabel, Credits, QuotaError
core/model/src/main/kotlin/dev/daloni/aqw/model/QuotaWindow.kt     # QuotaWindow, WindowKind
core/model/src/main/kotlin/dev/daloni/aqw/model/QuotaStatus.kt
core/model/src/main/kotlin/dev/daloni/aqw/model/serial/InstantIso.kt        # KSerializer<kotlin.time.Instant> as ISO-8601 'Z'
core/model/src/main/kotlin/dev/daloni/aqw/model/serial/LenientEnumSerializer.kt  # unknown -> fallback (UNKNOWN / OTHER)
core/model/src/main/kotlin/dev/daloni/aqw/model/AqwJson.kt          # val AqwJson = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true; coerceInputValues = true }
core/model/src/main/kotlin/dev/daloni/aqw/model/Derived.kt          # fun AgentQuota.mostConstrained(): QuotaWindow?, fun QuotaWindow.isExpired(now)
core/model/src/test/kotlin/dev/daloni/aqw/model/SnapshotSerializationTest.kt
core/model/src/test/resources/snapshot-v1-example.json   # = "examples[0]" of docs/snapshot.schema.json
core/model/src/test/resources/snapshot-v1-future.json    # extra unknown fields + status "paused" + kind "daily"

core/provider-api/build.gradle.kts                        # aqw.jvm.library; api(project(":core:model")), api(kotlinx-coroutines-core)
core/provider-api/src/main/kotlin/dev/daloni/aqw/provider/Secret.kt
core/provider-api/src/main/kotlin/dev/daloni/aqw/provider/Credentials.kt     # CredentialOwnership, ProviderCredentials, CredentialHandle, InMemoryCredentialHandle
core/provider-api/src/main/kotlin/dev/daloni/aqw/provider/CredentialSpec.kt  # CredentialSpec, CredentialField, CredentialImporter
core/provider-api/src/main/kotlin/dev/daloni/aqw/provider/Http.kt            # HttpRequest, HttpResponse, HttpTransport, RetryAfter.parse()
core/provider-api/src/main/kotlin/dev/daloni/aqw/provider/QuotaProvider.kt   # QuotaProvider, ProviderContext, SafeLogger, ProviderRegistry
core/provider-api/src/main/kotlin/dev/daloni/aqw/provider/QuotaDataSource.kt
core/provider-api/src/main/kotlin/dev/daloni/aqw/provider/Redactor.kt        # regexes for bearer/sk-ant/rt_/eyJ JWT/json token fields
core/provider-api/src/main/kotlin/dev/daloni/aqw/provider/Jwt.kt             # decodePayload(jwt): JsonObject? (no verification), expOf(jwt)
core/provider-api/src/main/kotlin/dev/daloni/aqw/provider/Slug.kt            # slug() per PROVIDERS.md
core/provider-api/src/main/kotlin/dev/daloni/aqw/provider/Results.kt         # helpers: AgentQuota.authMissing(...), .error(...), .rateLimited(...)
core/provider-api/src/test/kotlin/...  (SecretTest, RedactorTest, RetryAfterTest, JwtTest, SlugTest, RegistryTest)
```

Use the exact signatures from ARCHITECTURE.md §4–§5. Status/kind enums must decode unknown
values to `UNKNOWN` / `OTHER` (custom `LenientEnumSerializer` keyed by `@SerialName`).

Acceptance:
- Round-trip: decode `snapshot-v1-example.json` → encode → decode gives equal objects;
  timestamps encode as `2026-12-04T18:00:05Z`.
- `snapshot-v1-future.json` decodes without exception; unknown status → `UNKNOWN`,
  unknown window kind → `OTHER`.
- `Secret("abc").toString()` does not contain `abc`; `Redactor.redact("Authorization: Bearer sk-ant-oat01-xyz")`
  contains neither `sk-ant` nor `xyz`.
- `RetryAfter.parse("120", now)` = now+120 s; RFC 1123 date parses; garbage → null.
- `./gradlew :core:model:test :core:provider-api:test` green.

## Phase 2 — `:core:http`

Files:
```
core/http/build.gradle.kts                    # aqw.jvm.library; api(project(":core:provider-api")); implementation(okhttp); test: mockwebserver3
core/http/src/main/kotlin/dev/daloni/aqw/http/OkHttpTransport.kt   # suspend via enqueue + suspendCancellableCoroutine; followRedirects(false); timeouts 10/20/30 s
core/http/src/main/kotlin/dev/daloni/aqw/http/UserAgent.kt         # "agent-quota-widget/<version> (<platform>)"
core/http/src/main/kotlin/dev/daloni/aqw/http/HostAllowList.kt     # rejects requests to hosts not allow-listed (configurable)
core/http/src/test/kotlin/dev/daloni/aqw/http/OkHttpTransportTest.kt
core/testing/... (NOT a module) -> put FakeTransport in :core:provider-api testFixtures:
core/provider-api/src/testFixtures/kotlin/dev/daloni/aqw/provider/testing/FakeTransport.kt  # queue of (matcher -> HttpResponse), records requests
```
Enable `java-test-fixtures` in `:core:provider-api` so providers can use
`testImplementation(testFixtures(project(":core:provider-api")))`.

Acceptance: MockWebServer test proves headers are sent, body returned, 3xx not followed,
cancellation cancels the call, disallowed host throws before any network I/O.

## Phase 3 — `:providers:claude`

Files:
```
providers/claude/build.gradle.kts            # aqw.jvm.library + serialization; api(":core:provider-api"); testImplementation(testFixtures(":core:provider-api"))
providers/claude/src/main/kotlin/dev/daloni/aqw/providers/claude/ClaudeApi.kt
    // const USAGE_URL = "https://api.anthropic.com/api/oauth/usage"
    // const BETA = "oauth-2025-04-20"; TOKEN_URL = "https://platform.claude.com/v1/oauth/token"
    // const LEGACY_TOKEN_URL = "https://console.anthropic.com/v1/oauth/token"
    // const CLIENT_ID = "9d1c250a-e61b-44d9-88ed-5944d1962f5e"
    // AUTHORIZE_URL = "https://claude.com/cai/oauth/authorize"; REDIRECT_URI = "https://platform.claude.com/oauth/code/callback"; SCOPES = "user:profile user:inference"
providers/claude/src/main/kotlin/dev/daloni/aqw/providers/claude/ClaudeDto.kt        # ClaudeUsageDto(fiveHour, sevenDay, sevenDayOauthApps, sevenDayOpus, sevenDaySonnet, extraUsage, limits: List<JsonElement>?), WindowDto(utilization: JsonElement?, resetsAt: String?), TokenResponseDto, CredentialsFileDto(claudeAiOauth)
providers/claude/src/main/kotlin/dev/daloni/aqw/providers/claude/ClaudeMapper.kt     # pure: (dto, credsExtras, now) -> List<QuotaWindow>, Credits?, plan
providers/claude/src/main/kotlin/dev/daloni/aqw/providers/claude/ClaudeTimestamps.kt # lenient ISO parser (offsets, 0–9 fraction digits)
providers/claude/src/main/kotlin/dev/daloni/aqw/providers/claude/ClaudeTokenRefresher.kt
providers/claude/src/main/kotlin/dev/daloni/aqw/providers/claude/ClaudePkceLogin.kt  # buildAuthorizeUrl(verifier, state); exchange(code#state)
providers/claude/src/main/kotlin/dev/daloni/aqw/providers/claude/ClaudeImporters.kt  # credentials JSON (outer/inner), bare sk-ant-oat01 / sk-ant-ort01
providers/claude/src/main/kotlin/dev/daloni/aqw/providers/claude/ClaudeProvider.kt
providers/claude/src/test/resources/fixtures/claude/
    usage_full.json             # five_hour + seven_day + seven_day_opus + extra_usage + limits[] (session, weekly_all, weekly_scoped Opus)
    usage_flat_only.json        # legacy: five_hour, seven_day, seven_day_sonnet; no limits
    usage_limits_scoped_new_model.json   # limits[] weekly_scoped with model "Fable" + an "All models" entry
    usage_free_plan.json        # five_hour: null, seven_day: null
    usage_nulls_and_garbage.json# utilization null / "12" (string) / true; resets_at with +00:00 and 6 fraction digits; malformed limits sibling
    usage_extra_enabled.json    # extra_usage enabled (monthly_limit, used_credits, currency "USD")
    credentials_file.json       # fake claudeAiOauth doc
    credentials_mcp_only.json   # {"mcpOAuth":{...}}
    token_refresh_ok.json       # {"access_token":"sk-ant-oat01-NEW","refresh_token":"sk-ant-ort01-NEW","expires_in":28800,"token_type":"Bearer"}
    token_refresh_invalid_grant.json  # {"error":"invalid_grant","error_description":"..."}
    error_429.json              # {"type":"error","error":{"type":"rate_limit_error","message":"..."}}
    error_403_scope.json        # body mentioning user:profile
providers/claude/src/test/kotlin/dev/daloni/aqw/providers/claude/
    ClaudeMapperTest.kt  ClaudeTimestampsTest.kt  ClaudeImportersTest.kt  ClaudeProviderTest.kt  ClaudePkceLoginTest.kt
```

Provider algorithm (`fetchQuota`):
1. `creds = ctx.credentials.read()` → null ⇒ `AUTH_MISSING`.
2. If OWNED and (`expiresAt` ≤ now+5 min or access token blank) ⇒ refresh first.
   If BORROWED and `expiresAt` < now ⇒ `AUTH_EXPIRED` code `borrowed_token_expired`
   (no network call).
3. GET usage. 200 ⇒ map ⇒ `OK`. 401 ⇒ if OWNED and not yet refreshed: refresh, persist via
   `ctx.credentials.update`, retry once; else `AUTH_EXPIRED` (`http_401`). 403 containing
   `user:profile` ⇒ `AUTH_EXPIRED` (`scope_missing`). 429 ⇒ `RATE_LIMITED` with
   `retry_after` (header or now+15 min). Other ⇒ `ERROR` (`http_<code>`). IOException ⇒
   `ERROR` (`network`). Serialization exception ⇒ `ERROR` (`parse`).
4. Refresh: JSON body; on 400/415 whose `error` is not `invalid_grant`, retry once
   form-encoded. `invalid_grant` or 401 ⇒ terminal `AUTH_EXPIRED` (`invalid_grant`).
   Keep old refresh token if response omits it. Guard with a per-provider `Mutex`.

Acceptance (all with `FakeTransport`, no network):
- `usage_full.json` → windows ids exactly `[session, weekly, weekly:opus]` with 37/61/12 %,
  correct `resets_at`, `credits == null` (extra disabled).
- `usage_limits_scoped_new_model.json` → contains `weekly:fable`, does **not** contain an
  "All models" scoped window.
- `usage_free_plan.json` → `OK`, empty windows, `error.code == "no_limits"`.
- `usage_nulls_and_garbage.json` → no exception; string/boolean utilizations skipped;
  `+00:00` microsecond timestamps parsed.
- Request assertions: GET has `Authorization: Bearer …`, `anthropic-beta: oauth-2025-04-20`,
  no `cedar_ember` query.
- 401 with OWNED → exactly one refresh POST to `platform.claude.com/v1/oauth/token`
  with JSON body containing `grant_type=refresh_token` and the client id, then a retried GET;
  the handle received the rotated refresh token.
- 401 with BORROWED → no POST; `AUTH_EXPIRED`. `update()` never called.
- Expired BORROWED → zero requests.
- refresh `invalid_grant` → `AUTH_EXPIRED` code `invalid_grant`.
- 429 with `Retry-After: 120` → `RATE_LIMITED`, `retry_after = now + 120 s` (fixed test clock).
- Importers: outer doc, inner object, bare oat/ort tokens recognized; random text → null;
  `credentials_mcp_only.json` → null (provider reports `no_claude_oauth`).
- PKCE: challenge = base64url(SHA-256(verifier)) without padding; URL contains all params
  from PROVIDERS.md §1.5; `exchange("CODE#STATE")` with wrong state fails without network.
- No test output or exception message contains any fake token string (assert via Redactor).

## Phase 4 — `:providers:codex`

Files:
```
providers/codex/build.gradle.kts
providers/codex/src/main/kotlin/dev/daloni/aqw/providers/codex/CodexApi.kt
    // USAGE_URL = "https://chatgpt.com/backend-api/wham/usage"; TOKEN_URL = "https://auth.openai.com/oauth/token"
    // CLIENT_ID = "app_EMoamEEZ73f0CkXaXp7hrann"; USER_AGENT = "codex-cli"; HEADER_ACCOUNT = "ChatGPT-Account-Id"
providers/codex/src/main/kotlin/dev/daloni/aqw/providers/codex/CodexDto.kt     # RateLimitStatusPayloadDto, RateLimitDetailsDto, WindowSnapshotDto(usedPercent: Double?, limitWindowSeconds: Long?, resetAfterSeconds: Long?, resetAt: Long?), AdditionalRateLimitDto, CreditsDto(balance: JsonElement?), AuthJsonDto, RefreshResponseDto
providers/codex/src/main/kotlin/dev/daloni/aqw/providers/codex/CodexMapper.kt  # duration-based kind classification; ids primary/secondary/extra:<slug>:primary|secondary
providers/codex/src/main/kotlin/dev/daloni/aqw/providers/codex/CodexTokenRefresher.kt
providers/codex/src/main/kotlin/dev/daloni/aqw/providers/codex/CodexImporters.kt  # auth.json (whole / tokens obj); derives expiresAt from JWT exp, account_id fallback from id_token claim
providers/codex/src/main/kotlin/dev/daloni/aqw/providers/codex/CodexProvider.kt
providers/codex/src/test/resources/fixtures/codex/
    usage_pro.json                  # primary 5h + secondary 7d, credits has_credits false
    usage_with_additional.json      # + additional_rate_limits (Spark), balance as string "12.50"
    usage_nulls.json                # rate_limit null; credits null; additional null
    usage_monthly_window.json       # primary limit_window_seconds 2592000
    usage_reset_after_only.json     # reset_at missing, reset_after_seconds present
    usage_limit_reached.json        # limit_reached true + rate_limit_reached_type
    usage_unknown_plan.json         # plan_type "galaxy_brain"
    auth_json.json                  # fake auth.json; access_token = fake JWT with exp, id_token with https://api.openai.com/auth claims
    auth_json_api_key.json          # tokens null, OPENAI_API_KEY set (fake)
    refresh_ok.json / refresh_invalid_grant.json
providers/codex/src/test/kotlin/...  CodexMapperTest, CodexImportersTest, CodexProviderTest
```
(Fake JWTs: build them in a test helper `fakeJwt(payloadJson)` = `b64url({"alg":"none"}).b64url(payload).` — never real tokens.)

Same algorithm as Claude; differences: `ChatGPT-Account-Id` header when `extras["account_id"]`
exists; expiry from JWT `exp`; refresh JSON `{grant_type, client_id, refresh_token}`;
response fields all optional (keep old values); codex "already used/expired/revoked"
messages or `invalid_grant` or 401 ⇒ terminal.

Acceptance:
- `usage_pro.json` → `primary` SESSION 5h 23 % reset `Instant.fromEpochSeconds(1764870000)`,
  `secondary` WEEKLY 41 %; `plan == "pro"`.
- Additional → ids `extra:codex-spark:primary` (SESSION) and `extra:codex-spark:secondary`
  (WEEKLY_SCOPED, scope = limit_name); balance "12.50" → 12.5.
- Monthly fixture → kind MONTHLY; reset_after-only → `resetsAt = fetchedAt + n`.
- Unknown plan string preserved; nulls fixture → OK with empty windows.
- Request has `ChatGPT-Account-Id` when known and `User-Agent: codex-cli`.
- 401 OWNED → refresh POST to `auth.openai.com/oauth/token` JSON with client id → retry;
  BORROWED → no refresh. API-key auth.json → `AUTH_MISSING` code `api_key_mode`.

## Phase 5 — `:providers:bundle` and `:core:snapshot`

Files:
```
providers/bundle/build.gradle.kts
providers/bundle/src/main/kotlin/dev/daloni/aqw/providers/BuiltInProviders.kt   # object BuiltInProviders { val all: List<QuotaProvider> = listOf(ClaudeProvider(), CodexProvider()); fun registry() = ProviderRegistry(all) }
providers/bundle/src/test/kotlin/.../BuiltInProvidersTest.kt                      # unique ids, every provider has ≥1 required credential field

core/snapshot/build.gradle.kts                        # aqw.jvm.library + serialization; api(":core:model"), api(":core:provider-api"); implementation(okhttp via :core:http)
core/snapshot/src/main/kotlin/dev/daloni/aqw/snapshot/SnapshotCodec.kt     # encode(snapshot): ByteArray; decode(bytes): DecodeResult (Plain | Envelope | UnsupportedVersion(v) | Invalid)
core/snapshot/src/main/kotlin/dev/daloni/aqw/snapshot/SnapshotCrypto.kt    # AES-256-GCM, 12-byte nonce, AAD "aqw-snapshot-v1"; newKey(): ByteArray(32); encodeKey/decodeKey b64url
core/snapshot/src/main/kotlin/dev/daloni/aqw/snapshot/SinkApi.kt           # SnapshotSink, SnapshotReader, ReadResult
core/snapshot/src/main/kotlin/dev/daloni/aqw/snapshot/gist/GistSink.kt     # PATCH /gists/{id}; create(): POST /gists public=false, file "aqw-snapshot.json"
core/snapshot/src/main/kotlin/dev/daloni/aqw/snapshot/gist/GistReader.kt   # GET /gists/{id}, ETag; truncated -> raw_url
core/snapshot/src/main/kotlin/dev/daloni/aqw/snapshot/http/HttpSink.kt / HttpReader.kt
core/snapshot/src/main/kotlin/dev/daloni/aqw/snapshot/ntfy/NtfySink.kt / NtfyReader.kt   # POST /{topic}; GET /{topic}/json?poll=1&since=latest (NDJSON, take last "message" event)
core/snapshot/src/main/kotlin/dev/daloni/aqw/snapshot/PairingUri.kt        # aqw://pair?v=1&sink=gist&id=<gistId>&key=<b64url>&kid=k1  (+http: url; ntfy: server, topic) parse/format
core/snapshot/src/test/...  SnapshotCodecTest, SnapshotCryptoTest, GistSinkReaderTest (MockWebServer with base URL override), NtfyReaderTest, PairingUriTest
core/snapshot/src/test/resources/  gist_get_response.json, ntfy_poll.ndjson
```
GitHub requests: `Accept: application/vnd.github+json`, `X-GitHub-Api-Version: 2022-11-28`,
`Authorization: Bearer <pat>` only if configured. Base URLs injectable for tests.

Acceptance:
- Every JSON file the codec writes validates against `docs/snapshot.schema.json`
  (add a test that loads the schema and checks required keys/enums with a tiny hand-written
  validator, or use `com.networknt:json-schema-validator` as **test-only** dependency —
  pin `1.5.x` stable if used).
- Crypto: encrypt→decrypt round trip; wrong key / tampered ciphertext / wrong AAD → failure;
  nonce unique across 1 000 encryptions.
- Gist: PATCH body shape exact; GET with `If-None-Match` → 304 → `NotModified`; truncated
  file → follows `raw_url`.
- Codec: `schema_version: 2` → `UnsupportedVersion(2)`.

## Phase 6 — `:collector` (macOS CLI)

Files:
```
collector/build.gradle.kts            # aqw.jvm.library + application + shadow; mainClass = dev.daloni.aqw.collector.MainKt; deps: providers:bundle, core:http, core:snapshot, clikt, qrcode
collector/src/main/kotlin/dev/daloni/aqw/collector/Main.kt                 # Clikt root "aqw-collector" + subcommands
collector/src/main/kotlin/dev/daloni/aqw/collector/cmd/OnceCommand.kt       # --dry-run, --print
collector/src/main/kotlin/dev/daloni/aqw/collector/cmd/RunCommand.kt        # --interval
collector/src/main/kotlin/dev/daloni/aqw/collector/cmd/DoctorCommand.kt
collector/src/main/kotlin/dev/daloni/aqw/collector/cmd/LoginCommand.kt      # login claude (PKCE manual code)
collector/src/main/kotlin/dev/daloni/aqw/collector/cmd/SinkCommand.kt       # sink gist --create|--id, sink http --url, sink ntfy --topic [--server]
collector/src/main/kotlin/dev/daloni/aqw/collector/cmd/PairCommand.kt       # prints QR + aqw:// URI; --rotate-key
collector/src/main/kotlin/dev/daloni/aqw/collector/cmd/LaunchAgentCommands.kt  # install-agent / uninstall-agent
collector/src/main/kotlin/dev/daloni/aqw/collector/config/CollectorConfig.kt  # JSON config, 0600, platform dirs
collector/src/main/kotlin/dev/daloni/aqw/collector/secrets/SecretStore.kt     # interface get/put/delete(account)
collector/src/main/kotlin/dev/daloni/aqw/collector/secrets/MacKeychainSecretStore.kt  # /usr/bin/security add-generic-password -U -s dev.daloni.aqw.collector -a <acct> -w <value> ; find-generic-password -w
collector/src/main/kotlin/dev/daloni/aqw/collector/secrets/FileSecretStore.kt         # Linux fallback, 0600
collector/src/main/kotlin/dev/daloni/aqw/collector/locators/CredentialLocator.kt      # interface { val agentId; fun locate(): LocatedCredentials? } (BORROWED)
collector/src/main/kotlin/dev/daloni/aqw/collector/locators/ClaudeKeychainLocator.kt  # security find-generic-password -s "Claude Code-credentials" -w ; parse via ClaudeImporters
collector/src/main/kotlin/dev/daloni/aqw/collector/locators/ClaudeFileLocator.kt      # $CLAUDE_CONFIG_DIR or ~/.claude/.credentials.json
collector/src/main/kotlin/dev/daloni/aqw/collector/locators/CodexAuthFileLocator.kt   # $CODEX_HOME or ~/.codex/auth.json
collector/src/main/kotlin/dev/daloni/aqw/collector/locators/Locators.kt               # registry: agentId -> ordered locators
collector/src/main/kotlin/dev/daloni/aqw/collector/Collector.kt     # resolves handle per agent (OWNED SecretStore first, then BORROWED locator), runs providers concurrently, carries forward last OK windows from last-snapshot.json when status != OK, builds snapshot, encrypts if key, publishes
collector/src/main/kotlin/dev/daloni/aqw/collector/ProcessRunner.kt # runs /usr/bin/security with args array (never through a shell), 10 s timeout, captures stdout ONLY into a Secret
collector/src/main/kotlin/dev/daloni/aqw/collector/LaunchAgentPlist.kt  # plist template (below)
collector/src/test/kotlin/...  CollectorTest (fake providers + fake sink + fake locators), ConfigTest, LaunchAgentPlistTest, LocatorParsingTest (temp dirs with fake files), PairCommandTest
scripts/aqw-collector                 # sh launcher: exec "$JAVA_HOME/bin/java" -jar "$(dirname "$0")/../lib/aqw-collector.jar" "$@"
```

Keychain read must use `ProcessBuilder("/usr/bin/security", "find-generic-password", "-s", "Claude Code-credentials", "-w")`
— never log stdout/stderr content; exit code 44 ⇒ not found ⇒ next locator; exit 36/51/128
or "User interaction is not allowed" ⇒ `AUTH_MISSING` code `keychain_denied`.

LaunchAgent `~/Library/LaunchAgents/dev.daloni.aqw.collector.plist`:
```xml
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
  <key>Label</key><string>dev.daloni.aqw.collector</string>
  <key>ProgramArguments</key><array>
    <string>/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home/bin/java</string>  <!-- resolved at install time -->
    <string>-jar</string><string>/Users/USER/.local/share/aqw-collector/aqw-collector.jar</string>
    <string>once</string>
  </array>
  <key>StartInterval</key><integer>600</integer>
  <key>RunAtLoad</key><true/>
  <key>StandardOutPath</key><string>/Users/USER/Library/Logs/aqw-collector.log</string>
  <key>StandardErrorPath</key><string>/Users/USER/Library/Logs/aqw-collector.log</string>
  <key>ProcessType</key><string>Background</string>
</dict></plist>
```
Install: copy shadow jar to `~/.local/share/aqw-collector/`, write plist, then
`launchctl bootout gui/$(id -u)/dev.daloni.aqw.collector 2>/dev/null; launchctl bootstrap gui/$(id -u) <plist>`.
Minimum interval enforced: 300 s.

Commands:
```bash
./gradlew :collector:shadowJar             # -> collector/build/libs/aqw-collector-all.jar
java -jar collector/build/libs/aqw-collector-all.jar --help
java -jar collector/build/libs/aqw-collector-all.jar doctor
java -jar collector/build/libs/aqw-collector-all.jar once --dry-run
```

Acceptance:
- Unit tests: with fake locators/providers/sink, `once` publishes a snapshot that passes the
  schema test; BORROWED handles throw on `update`; a failing agent doesn't prevent others;
  carry-forward keeps last OK windows with new status/error; encrypted output when a key is
  configured; config file created with `0600`.
- `--dry-run` prints the snapshot JSON and **no** string matching the Redactor patterns.
- `doctor` output lists for each agent: source found (keychain/file/owned), `expires in …`
  or `expired`, never token characters (test with fake files).
- Manual (user, not CI): `doctor` once interactively → "Always Allow" Keychain prompt;
  `sink gist --create`; `install-agent`; gist updates every interval.

## Phase 7 — Android data layer: `:datasource:direct`, `:datasource:remote`

Files:
```
datasource/direct/build.gradle.kts           # aqw.android.library + serialization; namespace dev.daloni.aqw.datasource.direct; deps providers:bundle, core:http, tink-android, datastore
datasource/direct/src/main/kotlin/dev/daloni/aqw/datasource/direct/CredentialVault.kt     # interface: read(agentId), write(agentId, StoredCredential), delete, list
datasource/direct/src/main/kotlin/dev/daloni/aqw/datasource/direct/TinkCredentialVault.kt # AndroidKeysetManager(keyset pref "aqw_keyset", master "android-keystore://aqw_master_key", AES256_GCM); DataStore<ByteArray> file "credentials.pb"; AAD "aqw-vault-v1:<agentId>"
datasource/direct/src/main/kotlin/dev/daloni/aqw/datasource/direct/StoredCredential.kt    # @Serializable(ownership, accessToken, refreshToken?, expiresAtEpochMs?, extras) — serialized only inside the vault
datasource/direct/src/main/kotlin/dev/daloni/aqw/datasource/direct/VaultCredentialHandle.kt
datasource/direct/src/main/kotlin/dev/daloni/aqw/datasource/direct/DirectDataSource.kt    # concurrent, 30 s per-provider timeout, skips agents blocked by retry_after
datasource/direct/src/test/kotlin/...  DirectDataSourceTest (in-memory vault + fake providers), VaultCredentialHandleTest

datasource/remote/build.gradle.kts           # aqw.android.library; deps core:snapshot
datasource/remote/src/main/kotlin/dev/daloni/aqw/datasource/remote/RemoteConfig.kt        # sink kind + coordinates (from PairingUri); key stored in CredentialVault under pseudo-agent "aqw-remote"
datasource/remote/src/main/kotlin/dev/daloni/aqw/datasource/remote/RemoteSnapshotDataSource.kt  # ETag cache, decrypt, decode, UnsupportedVersion -> error state
datasource/remote/src/test/kotlin/...  RemoteSnapshotDataSourceTest (fake reader)
```
Tink usage: `AeadConfig.register()`; `AndroidKeysetManager.Builder().withSharedPref(ctx, "aqw_keyset", "aqw_keyset_prefs").withKeyTemplate(KeyTemplates.get("AES256_GCM")).withMasterKeyUri("android-keystore://aqw_master_key").build().keysetHandle.getPrimitive(RegistryConfiguration.get(), Aead::class.java)`.
If the keyset cannot be decrypted (Keystore wiped / restored device) → delete vault +
keyset and surface "credentials lost, please re-add" (never crash).

Implementation note: the vault wraps its Tink keyset directly with AndroidKeystoreKmsClient
using the encrypted Tink reader and writer. This makes Keystore availability mandatory
and prevents AndroidKeysetManager from falling back to a cleartext keyset.

Acceptance: unit tests green (`./gradlew :datasource:direct:testDebugUnitTest
:datasource:remote:testDebugUnitTest`); vault tests that need Keystore are
`androidTest` (instrumented, optional) — JVM tests use an in-memory `CredentialVault`.

## Phase 8 — `:widget` (Glance)

Files:
```
widget/build.gradle.kts                      # aqw.android.library + kotlin-compose; deps core:model, glance-appwidget, glance-material3, work-runtime-ktx
widget/src/main/kotlin/dev/daloni/aqw/widget/WidgetState.kt          # display model: rows(agentName, badge, bars(label, percent?, resetText, dimmed)), updatedText
widget/src/main/kotlin/dev/daloni/aqw/widget/WidgetStateMapper.kt    # pure: (QuotaSnapshot?, now, staleness, WidgetConfig) -> WidgetState  ← unit-tested
widget/src/main/kotlin/dev/daloni/aqw/widget/WidgetStateStore.kt     # interface the app implements (Flow<WidgetState>) + GlanceStateDefinition backed by app DataStore
widget/src/main/kotlin/dev/daloni/aqw/widget/QuotaGlanceWidget.kt    # SizeMode.Responsive(setOf(DpSize(110.dp,40.dp), DpSize(180.dp,110.dp), DpSize(250.dp,180.dp)))
widget/src/main/kotlin/dev/daloni/aqw/widget/QuotaWidgetReceiver.kt
widget/src/main/kotlin/dev/daloni/aqw/widget/RefreshAction.kt        # ActionCallback -> enqueues "aqw-refresh-now" expedited OneTimeWork (worker class name injected via a registry object set by :app)
widget/src/main/kotlin/dev/daloni/aqw/widget/ui/QuotaBar.kt          # LinearProgressIndicator + label + reset countdown; color: <70 % primary, 70–90 tertiary, ≥90 error
widget/src/main/res/xml/aqw_widget_info.xml   # minWidth 110dp, minHeight 40dp, resizeMode horizontal|vertical, updatePeriodMillis 0, targetCellWidth 2, targetCellHeight 1, previewLayout, widgetCategory home_screen
widget/src/main/res/layout/widget_preview.xml, values/strings.xml
widget/src/main/AndroidManifest.xml          # <receiver android:name=".QuotaWidgetReceiver" android:exported="true"> APPWIDGET_UPDATE + meta-data
widget/src/test/kotlin/dev/daloni/aqw/widget/WidgetStateMapperTest.kt
```
Rendering rules from ARCHITECTURE §8 (badges per status, dim when stale, "reset — ?" when
`resets_at` < now, "updated N min ago", most-constrained window in the small size).

Acceptance: `WidgetStateMapperTest` covers OK, STALE (by age), AUTH_EXPIRED with last known
windows, RATE_LIMITED, expired reset, empty snapshot ("Tap to set up"), ordering by agent.

## Phase 9 — `:app`

Files:
```
app/build.gradle.kts                  # aqw.android.application + kotlin-compose + serialization; applicationId dev.daloni.aqw; versionCode 1; versionName "0.1.0"; release minify on with proguard-rules.pro (kotlinx.serialization + Tink keep rules)
app/proguard-rules.pro
app/src/main/AndroidManifest.xml      # INTERNET, ACCESS_NETWORK_STATE; allowBackup=false; dataExtractionRules; usesCleartextTraffic=false; networkSecurityConfig; intent-filter for aqw://pair (VIEW, BROWSABLE)
app/src/main/res/xml/data_extraction_rules.xml, network_security_config.xml
app/src/main/kotlin/dev/daloni/aqw/app/AqwApplication.kt      # builds AppContainer; schedules periodic work; Tink AeadConfig.register()
app/src/main/kotlin/dev/daloni/aqw/app/AppContainer.kt        # manual DI: transport, registry, vault, data sources, repository
app/src/main/kotlin/dev/daloni/aqw/app/data/QuotaRepository.kt   # refresh(), snapshot Flow, merge policy, staleness, retry-after bookkeeping
app/src/main/kotlin/dev/daloni/aqw/app/data/SnapshotStore.kt     # DataStore<QuotaSnapshot?> JSON serializer (file "snapshot.json")
app/src/main/kotlin/dev/daloni/aqw/app/data/SettingsStore.kt     # Preferences DataStore: mode per agent (direct/remote/off), remote config (non-secret), widget config
app/src/main/kotlin/dev/daloni/aqw/app/work/RefreshWorker.kt     # CoroutineWorker; periodic "aqw-refresh" 15 min CONNECTED + backoff; one-time "aqw-refresh-now" expedited
app/src/main/kotlin/dev/daloni/aqw/app/work/WorkScheduler.kt
app/src/main/kotlin/dev/daloni/aqw/app/ui/MainActivity.kt        # FLAG_SECURE on credential screens
app/src/main/kotlin/dev/daloni/aqw/app/ui/theme/Theme.kt         # Material 3, dynamic color
app/src/main/kotlin/dev/daloni/aqw/app/ui/home/HomeScreen.kt + HomeViewModel.kt          # list agents, bars, status, pull-to-refresh
app/src/main/kotlin/dev/daloni/aqw/app/ui/agent/AgentSetupScreen.kt + ViewModel          # generic form from CredentialSpec; "Paste file" importer; Claude "Sign in (own token)" PKCE flow; Codex read-only vs take-ownership toggle with warning
app/src/main/kotlin/dev/daloni/aqw/app/ui/remote/RemoteSetupScreen.kt + ViewModel        # paste/scan aqw://pair URI, or manual gist id / http url / ntfy topic; key
app/src/main/kotlin/dev/daloni/aqw/app/ui/settings/SettingsScreen.kt                    # refresh interval info, widget options (show scoped windows), clear all data
app/src/test/kotlin/...  QuotaRepositoryTest (merge/staleness/retry-after), AgentSetupViewModelTest (importer selection), RefreshWorkerTest (work-testing TestListenableWorkerBuilder)
```
Navigation: a simple sealed `Screen` state in the activity (no navigation library needed).
QR scanning is out of scope for v1 (paste the `aqw://pair` URI or open it as a link from
the Mac; the `pair` command also prints the URI).

Acceptance:
- `./gradlew :app:assembleDebug` produces `app/build/outputs/apk/debug/app-debug.apk`.
- `./gradlew build` green (unit tests + Android lint, `lint { warningsAsErrors = false; abortOnError = true }`).
- `./gradlew :app:assembleRelease` succeeds with R8 (unsigned is fine) — proves keep rules.
- Manual on device/emulator (`adb install -r app/build/outputs/apk/debug/app-debug.apk`):
  add widget, configure remote gist from a `once --dry-run`-style test gist containing the
  schema example, widget shows Claude 37/61/12 % and Codex "Re-auth"; refresh button
  triggers work (`adb shell dumpsys jobscheduler | grep aqw`).
- `adb logcat | grep -E "sk-ant|eyJ|rt_"` shows nothing while using the app.

## Phase 10 — Docs, CI, release hygiene

- README: screenshots placeholder, install (APK from Releases), both modes step by step,
  security notes, unofficial-API disclaimer, "add a provider" link to ARCHITECTURE §5.1.
- `docs/COLLECTOR.md`: install, Keychain "Always Allow", sinks, pairing, troubleshooting.
- CI: `./gradlew build :collector:shadowJar`; upload `app-debug.apk` and
  `aqw-collector-all.jar` as artifacts. Add a job that greps the repo for token-like
  patterns (`sk-ant-o[ar]t01-[A-Za-z0-9_-]{20,}`, `eyJ[A-Za-z0-9_-]{20,}\.[A-Za-z0-9_-]{20,}\.[A-Za-z0-9_-]{10,}`)
  and fails if any are found outside obviously fake fixtures (fixtures must use `FAKE` in the value).
- `SECURITY.md` (how to report), `CONTRIBUTING.md` (provider checklist).

## Later / optional phases

1. **opencode**: `OpencodeAuthLocator` (BORROWED reuse of `anthropic`/`openai` OAuth entries in
   `~/.local/share/opencode/auth.json`) and `:providers:opencode` for OpenCode Go
   (`GET https://opencode.ai/zen/go/v1/usage`) — re-verify endpoint first (PROVIDERS §4).
2. Codex device-code login on the phone (PROVIDERS §2.4) once endpoints are pinned.
3. QR scanning in the app (CameraX + ML Kit barcode) for pairing.
4. GraalVM native-image build of the collector (single binary, no JDK needed).
5. Threshold notifications (e.g. weekly ≥ 90 %).
6. Gemini CLI / Copilot providers.

## Build & test command reference

```bash
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
./gradlew build                                   # everything: compile, unit tests, lint
./gradlew test                                    # JVM unit tests (all JVM modules)
./gradlew testDebugUnitTest                       # Android modules' unit tests
./gradlew :providers:claude:test --tests '*ClaudeMapperTest*'
./gradlew :app:assembleDebug
./gradlew :collector:shadowJar
./gradlew :app:lintDebug
./gradlew dependencies --configuration releaseRuntimeClasspath -p app   # audit
```
