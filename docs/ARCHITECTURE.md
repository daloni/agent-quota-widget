# Architecture — agent-quota-widget

> This document describes the v1 design. See
> [IMPLEMENTATION_PLAN.md](IMPLEMENTATION_PLAN.md) for the ordered build plan and
> [PROVIDERS.md](PROVIDERS.md) for the upstream API details.

## 1. Vision

An Android home-screen widget (plus a small companion app) that shows the **current usage
quotas of AI coding agents** at a glance:

| Agent | Windows shown (v1) |
|---|---|
| **Claude Code** (Pro / Max subscription) | 5-hour session, 7-day weekly, 7-day per-model (Opus / Sonnet / any `weekly_scoped` model) |
| **OpenAI Codex** (ChatGPT plan) | primary window (usually 5 h), secondary window (usually 7 d), `additional_rate_limits[]` (e.g. model-specific) |

Design goals:

1. **Extensible** – adding an agent (opencode, Gemini CLI, Copilot, …) means writing one
   provider module and registering it in one place. No changes to the widget, the app UI,
   the snapshot format or the collector are needed.
2. **Two data paths**, both first-class:
   - **Direct mode** – the phone holds the agent credentials (encrypted) and calls the
     usage endpoints itself.
   - **Collector mode** – a small CLI on the Mac reads the credentials that Claude Code and
     Codex already store locally, fetches quotas, and publishes a **normalized snapshot**
     (no secrets) to a *sink* (GitHub Gist, own HTTP endpoint, ntfy). The phone only reads
     that snapshot.
3. **Secure by default** – tokens never leave their owner device in collector mode, are
   encrypted at rest in direct mode, and are never logged.
4. **Honest states** – the widget distinguishes fresh / stale / auth-expired / rate-limited /
   unknown instead of showing a misleading "0 %".

Non-goals (v1): cost/token accounting from local logs, notifications, iOS, multi-account per
agent (the model allows it, the UI does not need it yet).

## 2. Module map

All "core", "providers" and "snapshot" modules are **pure Kotlin/JVM** (no Android
dependencies) so that the Android app *and* the macOS collector share exactly the same
parsing, mapping and serialization code.

```mermaid
flowchart TB
  subgraph JVM["Pure Kotlin/JVM (shared)"]
    model[":core:model<br/>QuotaSnapshot, AgentQuota,<br/>QuotaWindow, AgentId, status"]
    api[":core:provider-api<br/>QuotaProvider, CredentialSpec,<br/>Secret, HttpTransport,<br/>QuotaDataSource"]
    http[":core:http<br/>OkHttp transport,<br/>redaction"]
    snap[":core:snapshot<br/>codec + envelope crypto,<br/>SnapshotSink / SnapshotReader<br/>(gist, http, ntfy)"]
    pc[":providers:claude"]
    px[":providers:codex"]
    pb[":providers:bundle<br/>BuiltInProviders.all"]
  end
  subgraph Android["Android"]
    dd[":datasource:direct<br/>DirectDataSource +<br/>encrypted CredentialVault"]
    dr[":datasource:remote<br/>RemoteSnapshotDataSource"]
    w[":widget<br/>Glance widget"]
    app[":app<br/>Compose UI, WorkManager,<br/>QuotaRepository, DI"]
  end
  subgraph Mac["macOS"]
    col[":collector<br/>CLI (Clikt) + launchd"]
  end
  api --> model
  http --> api
  snap --> model
  pc --> api
  px --> api
  pb --> pc & px
  dd --> pb & http
  dr --> snap & api
  w --> model
  app --> dd & dr & w
  col --> pb & http & snap
```

| Module | Type | Responsibility |
|---|---|---|
| `:core:model` | Kotlin JVM | Versioned, `@Serializable` normalized model. No I/O. |
| `:core:provider-api` | Kotlin JVM | Contracts: `QuotaProvider`, `CredentialSpec`, `ProviderCredentials`, `Secret`, `HttpTransport`, `QuotaDataSource`, errors. Depends only on `:core:model`. |
| `:core:http` | Kotlin JVM | `OkHttpTransport` implementing `HttpTransport`; header redaction; user-agent. |
| `:core:snapshot` | Kotlin JVM | `SnapshotCodec` (JSON ↔ `QuotaSnapshot`, schema-version check), `SnapshotCrypto` (optional AES-256-GCM envelope), `SnapshotSink` / `SnapshotReader` + implementations for GitHub Gist, plain HTTP, ntfy. |
| `:providers:claude` | Kotlin JVM | Claude OAuth usage + token refresh + credential importers. |
| `:providers:codex` | Kotlin JVM | ChatGPT `wham/usage` + token refresh + `auth.json` importer. |
| `:providers:bundle` | Kotlin JVM | `BuiltInProviders.all: List<QuotaProvider>` — **the single registration point**. |
| `:datasource:direct` | Android library | `DirectDataSource`: runs providers on-device with credentials from `CredentialVault` (Tink AEAD + Android Keystore + DataStore). |
| `:datasource:remote` | Android library | `RemoteSnapshotDataSource`: reads a snapshot via a `SnapshotReader`, decrypts if needed, marks staleness. |
| `:widget` | Android library | Jetpack Glance `GlanceAppWidget` + receiver; renders from `WidgetState` only. |
| `:app` | Android application | Compose settings UI (add agent, paste credentials, choose data source, pairing), `QuotaRepository`, `RefreshWorker` (WorkManager), manual DI container. |
| `:collector` | Kotlin JVM application | CLI `aqw-collector` (`run`, `once`, `login`, `pair`, `install-agent`, `doctor`); reads local credentials (Keychain / files), uses providers, publishes via sinks. |

## 3. Data flow

### 3.1 Direct mode (phone talks to the agents)

```mermaid
sequenceDiagram
  autonumber
  participant WM as WorkManager (RefreshWorker)
  participant Repo as QuotaRepository
  participant DS as DirectDataSource
  participant V as CredentialVault (Tink/Keystore)
  participant P as QuotaProvider (claude/codex)
  participant API as Upstream usage API
  participant St as SnapshotStore (DataStore)
  participant W as Glance widget
  WM->>Repo: refresh()
  Repo->>DS: load()
  loop each enabled agent
    DS->>V: read credentials(agentId)
    DS->>P: fetchQuota(ctx)
    P->>API: GET usage (Bearer access token)
    alt 401 / token expired and credentials are OWNED
      P->>API: POST oauth/token (refresh_token)
      P->>V: update(new tokens) via CredentialHandle
      P->>API: retry GET usage
    end
    P-->>DS: AgentQuota (status OK / AUTH_EXPIRED / RATE_LIMITED / ERROR)
  end
  DS-->>Repo: QuotaSnapshot(source = DIRECT)
  Repo->>St: persist merged snapshot (keeps last good windows)
  Repo->>W: updateAll()
  W->>St: read WidgetState
```

### 3.2 Collector mode (Mac publishes, phone reads)

```mermaid
sequenceDiagram
  autonumber
  participant L as launchd (every N min)
  participant C as aqw-collector
  participant K as macOS Keychain / ~/.codex/auth.json
  participant P as QuotaProvider (shared code)
  participant API as Upstream usage API
  participant S as SnapshotSink (Gist / HTTP / ntfy)
  participant R as RemoteSnapshotDataSource (phone)
  participant W as Glance widget
  L->>C: aqw-collector once
  C->>K: read credentials (read-only for BORROWED sources)
  C->>P: fetchQuota(ctx)
  P->>API: GET usage
  P-->>C: AgentQuota
  C->>C: build QuotaSnapshot (source = COLLECTOR), optional encryption
  C->>S: publish(snapshot JSON)
  Note over R: Phone WorkManager (15 min) or widget refresh tap
  R->>S: read latest (no agent tokens on phone)
  R-->>W: QuotaSnapshot -> WidgetState (stale if generatedAt too old)
```

The phone can mix sources: e.g. Claude from the collector and Codex direct. The
`QuotaRepository` merges per agent, preferring the **most recently fetched OK** entry.

## 4. Normalized data model (`:core:model`)

The same model is serialized into the published snapshot (see
[snapshot.schema.json](snapshot.schema.json)). Field names in JSON are `snake_case`
(`@SerialName`), timestamps are ISO-8601 UTC strings, percentages are `0.0..100.0`.

```kotlin
package dev.daloni.aqw.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Instant

const val SNAPSHOT_SCHEMA_VERSION = 1

/** Stable, lowercase, [a-z0-9-] identifier of an agent: "claude", "codex", "opencode", ... */
@Serializable
@JvmInline
value class AgentId(val value: String) {
    init { require(REGEX.matches(value)) { "invalid AgentId" } }
    companion object {
        private val REGEX = Regex("^[a-z][a-z0-9-]{1,31}$")
        val CLAUDE = AgentId("claude")
        val CODEX = AgentId("codex")
    }
}

@Serializable
data class QuotaSnapshot(
    @SerialName("schema_version") val schemaVersion: Int = SNAPSHOT_SCHEMA_VERSION,
    @SerialName("generated_at") @Serializable(InstantIso::class) val generatedAt: Instant,
    val source: SnapshotSource,
    val agents: List<AgentQuota>,
)

@Serializable
data class SnapshotSource(
    val kind: SourceKind,                 // DIRECT | COLLECTOR
    val producer: String,                 // e.g. "aqw-collector/0.1.0" or "aqw-android/0.1.0"
    val host: String? = null,             // optional, user-configurable label (never the real hostname by default)
    @SerialName("interval_seconds") val intervalSeconds: Long? = null, // producer's refresh cadence (for staleness)
)

@Serializable enum class SourceKind { @SerialName("direct") DIRECT, @SerialName("collector") COLLECTOR }

@Serializable
data class AgentQuota(
    @SerialName("agent_id") val agentId: AgentId,
    @SerialName("display_name") val displayName: String,
    val plan: String? = null,                         // "max_20x", "pro", "plus", ... (provider-specific, lowercase)
    val account: AccountLabel? = null,
    val status: QuotaStatus,
    val windows: List<QuotaWindow> = emptyList(),
    val credits: Credits? = null,
    @SerialName("fetched_at") @Serializable(InstantIso::class) val fetchedAt: Instant,
    val error: QuotaError? = null,
)

/** Never an email by default: a user-chosen label or a short hash. */
@Serializable
data class AccountLabel(val label: String)

@Serializable
data class QuotaWindow(
    /** Stable id within the agent, used by widget config: "session", "weekly", "weekly:opus", "primary", "extra:codex-spark:secondary", ... */
    val id: String,
    val kind: WindowKind,
    val label: String,                                   // human label: "5h", "Week", "Opus week"
    @SerialName("used_percent") val usedPercent: Double, // clamped 0..100
    @SerialName("resets_at") @Serializable(InstantIso::class) val resetsAt: Instant? = null,
    @SerialName("window_seconds") val windowSeconds: Long? = null,
    val scope: String? = null,                           // model/feature name for scoped windows ("Opus", "GPT-5-Codex-Spark")
    @SerialName("limit_reached") val limitReached: Boolean? = null,
)

@Serializable
enum class WindowKind {
    @SerialName("session") SESSION,          // rolling short window (Claude 5h, Codex primary)
    @SerialName("weekly") WEEKLY,            // 7-day overall
    @SerialName("weekly_scoped") WEEKLY_SCOPED, // 7-day per model / feature
    @SerialName("monthly") MONTHLY,
    @SerialName("other") OTHER,
}

@Serializable
data class Credits(
    val unlimited: Boolean? = null,
    val balance: Double? = null,
    val currency: String? = null,             // "USD" or null when the unit is "credits"
    @SerialName("used") val used: Double? = null,
    @SerialName("limit") val limit: Double? = null,
)

@Serializable
enum class QuotaStatus {
    @SerialName("ok") OK,
    @SerialName("stale") STALE,                 // data older than staleness threshold (set by consumers, never by providers)
    @SerialName("auth_missing") AUTH_MISSING,   // no credentials configured
    @SerialName("auth_expired") AUTH_EXPIRED,   // 401 / invalid_grant / expired and not refreshable
    @SerialName("rate_limited") RATE_LIMITED,   // 429 from the usage endpoint
    @SerialName("error") ERROR,                 // network / 5xx / parse failure
    @SerialName("unknown") UNKNOWN,             // forward-compat for statuses added later
}

@Serializable
data class QuotaError(
    val code: String,                           // machine code: "http_401", "invalid_grant", "parse", "network", "scope_missing", ...
    val message: String,                        // human, already redacted, no tokens
    @SerialName("retry_after") @Serializable(InstantIso::class) val retryAfter: Instant? = null,
)
```

Rules:

- **Versioning**: `schema_version` is an integer. Readers accept `== SNAPSHOT_SCHEMA_VERSION`
  and, for forward compatibility, ignore unknown fields (`Json { ignoreUnknownKeys = true;
  coerceInputValues = true }`). Unknown enum values decode to `UNKNOWN`/`OTHER` via
  `coerceInputValues` + defaults or a custom serializer. A breaking change bumps the integer
  and the reader shows "update the app" for higher versions.
- `kotlin.time.Instant` (stable since Kotlin 2.3) with an explicit `InstantIso` serializer in
  `:core:model` so the wire format never depends on library defaults.
- Window ids are stable so the widget configuration can pin a window
  (e.g. show only `claude/weekly:opus`).
- A provider must **never** fabricate a window: missing upstream data ⇒ the window is absent.

## 5. Provider contract (`:core:provider-api`)

```kotlin
package dev.daloni.aqw.provider

import dev.daloni.aqw.model.*
import kotlin.time.Clock
import kotlin.time.Instant

/** A secret string that cannot leak via toString()/logs/serialization by accident. */
@JvmInline
value class Secret(private val raw: String) {
    fun reveal(): String = raw
    override fun toString(): String = "Secret(***${raw.length})"
}

/** Who may rotate the credential. Refresh-token rotation invalidates the previous refresh token. */
enum class CredentialOwnership {
    /** Obtained by this app/collector itself (own OAuth login or explicitly handed over). May refresh & persist. */
    OWNED,
    /** Read from another tool's store (Claude Code Keychain, ~/.codex/auth.json). Read-only: NEVER refresh. */
    BORROWED,
}

data class ProviderCredentials(
    val accessToken: Secret,
    val refreshToken: Secret? = null,
    val expiresAt: Instant? = null,
    /** Provider-specific non-secret extras, e.g. "account_id" (Codex), "subscription_type" (Claude). */
    val extras: Map<String, String> = emptyMap(),
)

interface CredentialHandle {
    val ownership: CredentialOwnership
    suspend fun read(): ProviderCredentials?
    /** Persist refreshed credentials. Throws IllegalStateException when ownership == BORROWED. */
    suspend fun update(credentials: ProviderCredentials)
}

/** Describes what the user can paste / what importers can parse, so the UI is generic. */
data class CredentialSpec(
    val fields: List<CredentialField>,
    /** Parses a pasted blob (e.g. whole ~/.codex/auth.json or .credentials.json) into credentials. */
    val importers: List<CredentialImporter> = emptyList(),
)

data class CredentialField(
    val key: String,              // "access_token", "refresh_token", "account_id"
    val label: String,
    val secret: Boolean,
    val required: Boolean,
    val help: String? = null,
)

fun interface CredentialImporter {
    /** Returns null if the blob is not recognized. Must not log the blob. */
    fun import(blob: String): ProviderCredentials?
}

// ---- HTTP abstraction (OkHttp-backed in :core:http, fake in tests) ----
data class HttpRequest(
    val method: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val body: ByteArray? = null,
    val contentType: String? = null,
)
data class HttpResponse(val code: Int, val headers: Map<String, List<String>>, val body: ByteArray) {
    fun header(name: String): String? = headers.entries.firstOrNull { it.key.equals(name, true) }?.value?.firstOrNull()
    fun bodyString(): String = body.decodeToString()
}
fun interface HttpTransport { suspend fun execute(request: HttpRequest): HttpResponse }

/** Everything a provider may touch. Providers do no other I/O. */
class ProviderContext(
    val http: HttpTransport,
    val credentials: CredentialHandle,
    val clock: Clock = Clock.System,
    val log: SafeLogger,
)

interface SafeLogger {           // implementations must run messages through Redactor
    fun debug(msg: String)
    fun warn(msg: String, t: Throwable? = null)
}

interface QuotaProvider {
    val id: AgentId
    val displayName: String
    val credentialSpec: CredentialSpec

    /**
     * Fetch current quota. MUST NOT throw for expected failures: map them to an AgentQuota
     * with status AUTH_MISSING / AUTH_EXPIRED / RATE_LIMITED / ERROR. May throw only
     * CancellationException.
     * Refresh tokens only if ctx.credentials.ownership == OWNED.
     */
    suspend fun fetchQuota(ctx: ProviderContext): AgentQuota
}

/** A source of complete snapshots for the app (direct or remote). */
interface QuotaDataSource {
    val id: String                       // "direct", "remote:gist", ...
    suspend fun load(): QuotaSnapshot
}

class ProviderRegistry(providers: List<QuotaProvider>) {
    private val byId = providers.associateBy { it.id }
    init { require(byId.size == providers.size) { "duplicate provider id" } }
    val all: List<QuotaProvider> get() = byId.values.toList()
    operator fun get(id: AgentId): QuotaProvider? = byId[id]
}
```

Provider internals follow the same shape for every agent:

```
providers/<agent>/src/main/kotlin/.../
  <Agent>Provider.kt        // implements QuotaProvider; orchestrates fetch -> (refresh) -> map
  <Agent>Api.kt             // builds HttpRequest(s); constants (URLs, headers, client_id)
  <Agent>Dto.kt             // @Serializable DTOs mirroring upstream JSON exactly (all fields nullable)
  <Agent>Mapper.kt          // DTO -> List<QuotaWindow>/AgentQuota (pure, unit-tested with fixtures)
  <Agent>TokenRefresher.kt  // refresh grant (only used for OWNED credentials)
  <Agent>Importers.kt       // CredentialImporter(s) for pasted files
providers/<agent>/src/test/resources/fixtures/*.json
```

### 5.1 How to add a new agent (checklist)

1. Research the endpoint; add a section to `docs/PROVIDERS.md` (URL, headers, sample
   anonymized response, mapping table, refresh flow, risks).
2. `settings.gradle.kts`: `include(":providers:<agent>")`; create
   `providers/<agent>/build.gradle.kts` (copy from `:providers:codex`; plugins
   `aqw.jvm.library` + kotlinx-serialization; depends on `:core:provider-api`).
3. Implement `Dto`, `Mapper`, `Api`, `Provider` (+ `TokenRefresher`, `Importers` if OAuth).
   Use `AgentId("<agent>")` and stable window ids (`"session"`, `"weekly"`, `"monthly"`, …).
4. Add fixtures under `src/test/resources/fixtures/` (anonymized!) and tests:
   mapper test per fixture, provider test with a `FakeTransport` covering 200 / 401 /
   401→refresh→200 (OWNED) / 401 BORROWED (no refresh) / 429 with `Retry-After` / malformed JSON.
5. Register: one line in `providers/bundle/.../BuiltInProviders.kt`.
6. (Optional) collector: add a `LocalCredentialLocator` for the agent's local credential
   store in `:collector` (`collector/.../locators/<Agent>Locator.kt`) and register it in
   `Locators.all`. Without it the collector can still use OWNED credentials via
   `aqw-collector login <agent>` if the provider supports a login flow.
7. (Optional) an icon `app/src/main/res/drawable/ic_agent_<agent>.xml`; fallback is a
   letter avatar, so this is cosmetic.

Nothing in `:widget`, `:core:model`, the snapshot schema or the sinks changes.

## 6. Data sources in the app

- `DirectDataSource(registry, vault, transport)` – for each agent with credentials in the
  vault, call `fetchQuota` concurrently (`coroutineScope { map { async } }`, per-provider
  timeout 30 s), wrap in `QuotaSnapshot(source = DIRECT)`.
- `RemoteSnapshotDataSource(reader, crypto?)` – `reader.read()` → bytes → (decrypt) →
  `SnapshotCodec.decode`. If the content hash / `generated_at` didn't change, return the
  cached snapshot (use `ETag`/`If-None-Match` for HTTP & Gist).
- `QuotaRepository` – owns `SnapshotStore` (Proto/JSON DataStore with the last merged
  snapshot), merges sources per agent, computes `STALE` (see §8), triggers
  `QuotaWidget().updateAll(context)`.
- `RefreshWorker` (`CoroutineWorker`) – unique periodic work (`"aqw-refresh"`, 15 min — the
  platform minimum, `NetworkType.CONNECTED`, exponential backoff) plus a one-time expedited
  work for the widget's refresh button and the app's pull-to-refresh.

Widget (`:widget`): `QuotaGlanceWidget : GlanceAppWidget` with `SizeMode.Responsive`
(small: one bar per agent = most constrained window; medium: session + weekly per agent;
large: all windows incl. scoped). It reads a `WidgetState` (derived, display-ready data,
including "updated 7 min ago" and status badges) from the repository's DataStore; it never
does network I/O. Tap → opens app; refresh icon → `actionRunCallback<RefreshAction>()`
which enqueues the expedited one-time work.

## 7. Collector (`:collector`)

**Language decision: Kotlin/JVM**, packaged as a fat jar (Shadow) with a shell launcher.

Why:
- Reuses `:providers:*`, `:core:model` and `:core:snapshot` verbatim — the parsing/mapping
  logic, which is the part that breaks when upstream APIs change, exists once and is tested
  once. A TS/Python collector would duplicate it and drift.
- The user already needs a JDK on the Mac to build the Android app (JDK 21, see plan).
- Startup cost (~0.3–0.6 s JVM) is irrelevant for a job that runs every few minutes.
- Upgrade path: GraalVM `native-image` for a single binary later (optional phase), without
  rewriting.

macOS releases include a Java 21 runtime for each architecture. The universal JAR uses an external Java 21 installation.
The LaunchAgent points to the installed bundle launcher or, for a standalone JAR, the absolute path of Java.

CLI surface (Clikt):

| Command | Purpose |
|---|---|
| `aqw-collector once [--dry-run] [--print]` | One collection + publish. `--dry-run` prints the snapshot instead of publishing (tokens never printed). |
| `aqw-collector run --interval 10m` | Foreground loop (for debugging; production uses launchd + `once`). |
| `aqw-collector setup` | Guides credential checks, sink setup, pairing, initial publication and macOS scheduling. |
| `aqw-collector doctor` | Checks which credential sources are readable, expiry times, sink reachability. Prints *presence* and expiry only, never values. |
| `aqw-collector login claude` | Optional: OWNED Claude credential via PKCE manual-code flow, stored in the collector's own Keychain item. |
| `aqw-collector sink gist --create` / `sink http --url ...` / `sink ntfy --topic ...` | Configure the sink. |
| `aqw-collector pair` | Prints a QR code (ANSI) + `aqw://pair?...` URI with sink coordinates and the optional encryption key for the phone. |
| `aqw-collector install-agent --interval 10m` / `uninstall-agent` | Writes/removes `~/Library/LaunchAgents/dev.daloni.aqw.collector.plist` and `launchctl bootstrap gui/$UID`. |

Credential locators (BORROWED, read-only):

| Agent | macOS | Linux |
|---|---|---|
| Claude | Keychain generic password, service `Claude Code-credentials` (account = `$USER`), read with `/usr/bin/security find-generic-password -s "Claude Code-credentials" -w`; JSON value with `claudeAiOauth` | `~/.claude/.credentials.json` (also honoured on macOS as fallback; `$CLAUDE_CONFIG_DIR` respected) |
| Codex | `$CODEX_HOME/auth.json` (default `~/.codex/auth.json`) | same |

Precedence per agent: OWNED credential in the collector's own Keychain item
(`dev.daloni.aqw.collector`, account `<agent>`) → BORROWED locator.

Why BORROWED is read-only: both Anthropic and OpenAI **rotate refresh tokens**. If the
collector refreshed Claude Code's token, Claude Code's stored refresh token would be
invalidated (Codex even reports "refresh token was already used"). When a BORROWED access
token is expired, the collector publishes `status = auth_expired` with code
`borrowed_token_expired` and message "Open Claude Code / Codex once to refresh, or run
`aqw-collector login claude`". Claude Code access tokens live ~8 h and are refreshed by Claude
Code whenever it runs; Codex access tokens are refreshed by the Codex CLI (every ~8 days or
near JWT `exp`). For users who don't use the CLI every day, `login` gives the collector its
own independent refresh token (OWNED) — recommended for Claude.

Keychain caveat: the first `security find-generic-password` access triggers a macOS dialog;
the user must run `aqw-collector doctor` interactively once and click **Always Allow**.
Claude Code rewrites its item periodically, which can reset the ACL; the collector reports
`auth_missing` with code `keychain_denied` (never blocks) and `doctor` explains how to
re-grant. launchd must be a **LaunchAgent** (user GUI session), not a LaunchDaemon.

Config: `~/Library/Application Support/aqw-collector/config.json` (Linux:
`$XDG_CONFIG_HOME/aqw-collector/config.json`), permissions `0600`, contains sink type,
gist id, enabled agents, interval, optional `host_label`. Secrets (gist PAT, encryption key,
OWNED tokens) live in the Keychain item `dev.daloni.aqw.collector` (Linux: a `0600` file
`secrets.json` in the same dir — documented as weaker).

### 7.1 Sinks

```kotlin
interface SnapshotSink {
    val id: String                                 // "gist", "http", "ntfy"
    suspend fun publish(payload: ByteArray, contentType: String)   // payload = encoded (maybe encrypted) snapshot
}
interface SnapshotReader {
    val id: String
    suspend fun read(previousEtag: String?): ReadResult   // NotModified | Data(bytes, etag)
}
```

| Sink | Publish (Mac) | Read (phone) | Auth |
|---|---|---|---|
| **GitHub Gist** (default) | `PATCH https://api.github.com/gists/{id}` with `{"files":{"aqw-snapshot.json":{"content": "..."}}}`; `POST /gists` with `"public": false` on `--create` | `GET https://api.github.com/gists/{id}` (`Accept: application/vnd.github+json`, `If-None-Match`), take `files["aqw-snapshot.json"].content` (if `truncated`, fetch `raw_url`) | Mac: classic PAT with `gist` scope (fine-grained PATs do **not** support gists) — or reuse `gh auth token`. Phone: **none** (secret gists are readable by id); optional classic PAT only to raise the 60 req/h unauthenticated limit. |
| **HTTP** (self-hosted) | `PUT {url}` body = payload, `Authorization: Bearer <write token>` | `GET {url}` with optional `Authorization: Bearer <read token>`, `ETag` support | user-defined |
| **ntfy** | `POST https://ntfy.sh/{topic}` body = payload (`X-Title: aqw-snapshot`; use encryption, ntfy topics are public by name) | `GET https://ntfy.sh/{topic}/json?poll=1&since=latest` → last message's `message` | optional access token |

**Secret gists are unlisted, not private**: anyone with the URL can read them. Therefore:
the snapshot never contains tokens or emails, and **envelope encryption** is offered (and
recommended for gist/ntfy): AES-256-GCM with a random 32-byte key generated by
`aqw-collector pair`, transferred to the phone via QR, stored on the phone in the
`CredentialVault`. Envelope format is defined in `snapshot.schema.json` (`$defs/envelope`):

```json
{ "aqw_envelope": 1, "alg": "A256GCM", "kid": "k1", "nonce": "<b64url 12 bytes>", "ciphertext": "<b64url>" }
```

AAD = the UTF-8 string `aqw-snapshot-v1`. Implemented with `javax.crypto` (available on JVM
and Android), so it lives in `:core:snapshot` and is shared.

## 8. Errors, states and staleness

| Situation | Provider result | Widget rendering |
|---|---|---|
| No credentials configured for an enabled agent | `AUTH_MISSING` | grey "Set up" chip |
| 401/403 on usage, OWNED, refresh OK | retry, `OK` | normal |
| 401 on usage + refresh `invalid_grant`/400/401, or BORROWED expired | `AUTH_EXPIRED` (code `invalid_grant` / `borrowed_token_expired`) | last known bars dimmed + "Re-auth" badge |
| 403 with body mentioning `user:profile` (Claude) | `AUTH_EXPIRED`, code `scope_missing` | "Token lacks usage scope" |
| 429 | `RATE_LIMITED`, `retry_after` from header (seconds or HTTP date) | last known bars + clock badge; worker skips that provider until `retry_after` |
| Network / 5xx / JSON parse error | `ERROR` (code `network` / `http_5xx` / `parse`) | last known bars + "!" badge |
| Unknown enum / status from a newer snapshot | `UNKNOWN` | last known bars |
| Data older than threshold | consumer sets `STALE` | bars dimmed + "updated 3 h ago" |

Staleness threshold: `max(3 × expected refresh interval, 30 min)`; expected interval is
15 min for direct and `source.interval_seconds` (the collector's configured interval) for
remote. Additionally a window
whose `resets_at` is in the past is displayed as **"reset — 0 %?"** (percentage shown as
unknown) until new data arrives, because the old percentage is definitely wrong.

Merge policy in `QuotaRepository`: per agent, if the new result is not `OK`, keep the last
`OK` windows but replace `status`/`error` → the widget can show both "what we last knew"
and "why it's not fresh".

## 9. Security

- **Never log tokens.** `Secret.toString()` is masked; `:core:http` installs a redacting
  layer that strips `Authorization`, `Cookie`, `ChatGPT-Account-Id` and any JSON field
  matching `(?i)(access|refresh|id)_?token` from debug output; OkHttp logging is disabled in
  release builds and at `HEADERS` level max in debug with `redactHeader(...)`. Error bodies
  from token endpoints are **not** stored (IdPs may echo credentials) — only status +
  `error` code.
- **Android storage**: `androidx.security:security-crypto` (EncryptedSharedPreferences) is
  deprecated, so the vault uses **Google Tink** (`tink-android`): an `AES256_GCM` AEAD
  keyset wrapped by an Android Keystore master key (`android-keystore://aqw_master_key`),
  keyset in a private SharedPreferences file; credentials are serialized to JSON, encrypted
  with AAD `aqw-vault-v1:<agentId>` and stored in a DataStore<ByteArray> file
  `credentials.pb`. Backup: `android:allowBackup="false"` and `dataExtractionRules`
  excluding everything, so tokens never reach Google backups/device transfer (the Keystore
  key would not survive anyway).
- Paste UI: `KeyboardType.Password`, `ImeOptions` no-personalized-learning
  (`imeOptions="flagNoPersonalizedLearning"` / Compose `KeyboardOptions(autoCorrect=false)`),
  clear clipboard offer after import, `FLAG_SECURE` on credential screens.
- Network: HTTPS only (`usesCleartextTraffic=false`, network security config), hosts
  allow-list per provider (`api.anthropic.com`, `platform.claude.com`, `chatgpt.com`,
  `auth.openai.com`, `api.github.com`, `ntfy.sh`, user-configured HTTP sink host).
  No redirects followed for authenticated requests to other hosts.
- **Collector**: never prints token values (`doctor` shows `present, expires in 3h12m`);
  config files `0600`; snapshot contains no secrets and no email unless
  `--include-account-label` with an explicit label.
- Refresh-token rotation: refresh only OWNED credentials; persist the new refresh token
  **before** returning (atomic DataStore update / Keychain `-U`), serialize refreshes per
  agent with a `Mutex` to avoid double-spend of a rotating token.
- Unofficial APIs: all endpoints are undocumented consumer endpoints; the app identifies
  itself honestly in `User-Agent` (`agent-quota-widget/<ver>`) except where a specific UA is
  known to be required (see PROVIDERS.md), polls no faster than every 5 min per account,
  and honours `Retry-After`.
