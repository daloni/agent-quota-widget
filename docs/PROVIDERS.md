# Providers — upstream APIs and mapping

> **All endpoints below are undocumented, consumer-facing APIs** used by the official CLIs.
> They can change or start rejecting third-party clients at any time. Every provider must
> parse defensively (all DTO fields nullable, unknown keys ignored) and degrade to an
> `ERROR`/`UNKNOWN` state rather than crash.
>
> Research date: **2026-12-04**. Sources are listed per section with a confidence tag:
> **[confirmed]** = seen in the official CLI source or in ≥2 independent, recently-maintained
> open-source clients; **[likely]** = one maintained client; **[uncertain]** = inferred / not
> verified.
>
> All tokens, ids and emails in examples are fake.

---

## 1. Claude Code (Anthropic, Pro / Max subscription)

Sources: `steipete/CodexBar` (`Sources/CodexBarCore/Providers/Claude/ClaudeOAuth/*`,
`docs/claude.md`, pushed 2026-12-04), `G-biggy/claude-pulse-android` (`ApiClient.kt`,
`TokenManager.kt`, `UsageData.kt`), `Isolyth/ClaudeUsageWidget` (`ClaudeApiService.kt`).

### 1.1 Credentials

Claude Code stores its subscription OAuth credentials as one JSON document:

- macOS: Keychain generic password, service **`Claude Code-credentials`**, account = macOS
  user name. Read: `security find-generic-password -s "Claude Code-credentials" -w`.
- Linux / fallback: `~/.claude/.credentials.json` (or `$CLAUDE_CONFIG_DIR/.credentials.json`).

```json
{
  "claudeAiOauth": {
    "accessToken": "sk-ant-oat01-FAKEFAKEFAKE",
    "refreshToken": "sk-ant-ort01-FAKEFAKEFAKE",
    "expiresAt": 1765000000000,
    "scopes": ["user:inference", "user:profile", "user:sessions:claude_code"],
    "subscriptionType": "max",
    "rateLimitTier": "default_claude_max_20x"
  }
}
```

- `expiresAt` is **epoch milliseconds**. Access tokens live ~8 h (`expires_in` ≈ 28800).
- The item may contain only `mcpOAuth` (MCP server tokens) and no `claudeAiOauth` on some
  Claude Code 2.1.x states → treat as `AUTH_MISSING` (code `no_claude_oauth`). [confirmed]
- Tokens from `claude setup-token` (long-lived, `user:inference` only) **cannot** read usage
  (needs `user:profile`) → usage returns 403 mentioning `user:profile` → `AUTH_EXPIRED`,
  code `scope_missing`. [confirmed]

Importer (`ClaudeCredentialsJsonImporter`): accepts the JSON above (whole document or just
the inner object), or a bare `sk-ant-oat01-…` access token, or a bare `sk-ant-ort01-…`
refresh token (then `expiresAt = 0` → refresh immediately; OWNED only).

### 1.2 Usage endpoint [confirmed]

```
GET https://api.anthropic.com/api/oauth/usage
Authorization: Bearer <accessToken>
anthropic-beta: oauth-2025-04-20
Accept: application/json
User-Agent: agent-quota-widget/<version>
```

Notes:
- `anthropic-beta: oauth-2025-04-20` is **required**.
- CodexBar additionally sends `?cedar_ember=1` (reset-credit inventory) and a
  `claude-cli/<ver> (external, cli)` User-Agent; on 400/403 it retries without the query.
  We don't need reset-credit inventory → **do not send `cedar_ember`**. If plain UA ever gets
  rejected, fall back to `User-Agent: claude-cli/2.1.0 (external, cli)` (config constant). [likely]
- Responses: `200` JSON; `401` → token expired/invalid; `403` with `user:profile` in body →
  scope missing; `429` (often `{"error":{"type":"rate_limit_error",...}}`) with optional
  `Retry-After` (seconds or HTTP-date). The endpoint rate-limits aggressively → never poll an
  account more often than every 5 min; honour `Retry-After`; on 429 without header back off
  15 min.

Example response (anonymized, union of shapes observed in the wild):

```json
{
  "five_hour":   { "utilization": 37.0, "resets_at": "2026-12-04T19:00:00.000000+00:00" },
  "seven_day":   { "utilization": 61.0, "resets_at": "2026-12-09T08:00:00.000000+00:00" },
  "seven_day_oauth_apps": null,
  "seven_day_opus":   { "utilization": 12.0, "resets_at": "2026-12-09T08:00:00.000000+00:00" },
  "seven_day_sonnet": null,
  "extra_usage": {
    "is_enabled": false, "monthly_limit": null, "used_credits": null,
    "utilization": null, "currency": null
  },
  "limits": [
    { "kind": "session", "group": "session", "percent": 37.0,
      "resets_at": "2026-12-04T19:00:00Z", "scope": null },
    { "kind": "weekly_all", "group": "weekly", "percent": 61.0,
      "resets_at": "2026-12-09T08:00:00Z", "scope": { "model": { "id": "all-models", "display_name": "All models" } } },
    { "kind": "weekly_scoped", "group": "weekly", "percent": 12.0,
      "resets_at": "2026-12-09T08:00:00Z", "scope": { "model": { "id": "claude-opus", "display_name": "Opus" } } }
  ]
}
```

Field semantics:
- `utilization` / `percent`: **0–100** (not 0–1). Can be a float. Ignore booleans/strings.
- `resets_at`: ISO-8601 with offset, microsecond precision possible → parse leniently
  (`OffsetDateTime`-style, accept `Z`, `+00:00`, 0–9 fractional digits). May be `null`.
- A window object may be `null` or `{"utilization": null}` (e.g. Free plan: both
  `five_hour` and `seven_day` null → no windows → status `OK` with empty windows and
  `error = {code:"no_limits"}`).
- `limits[]` is the **newer** shape and supersedes the flat `seven_day_*` model keys for
  scoped weekly limits. Promotional model scopes (any display name) appear here.
- Other keys seen and ignored in v1: `seven_day_routines` / `seven_day_cowork` (routine
  window), `iguana_necktie` (cloud credits), `cedar_ember` (reset inventory).

### 1.3 Mapping → normalized model

Parse into `ClaudeUsageDto` (all nullable, `JsonObject` for `limits` entries so a malformed
sibling doesn't break the rest). Then:

| Upstream | `QuotaWindow.id` | kind | label | notes |
|---|---|---|---|---|
| `five_hour.utilization` | `session` | SESSION | `5h` | `window_seconds = 18000`; absent if null |
| `seven_day.utilization` (fallback `seven_day_oauth_apps`) | `weekly` | WEEKLY | `Week` | `604800` |
| `seven_day_opus` | `weekly:opus` | WEEKLY_SCOPED | `Opus week` | scope `Opus` |
| `seven_day_sonnet` | `weekly:sonnet` | WEEKLY_SCOPED | `Sonnet week` | scope `Sonnet` |
| `limits[]` where `kind == "weekly_scoped"` and model is not "All models" | `weekly:<slug(model.id ?: display_name)>` | WEEKLY_SCOPED | `<display_name> week` | dedupe by id; **overrides** the flat key with same slug |
| `limits[]` `kind == "session"` / `"weekly_all"` | only used if the flat `five_hour` / `seven_day` keys are absent | | | |
| `extra_usage` (if `is_enabled`) | → `Credits(used = used_credits, limit = monthly_limit, currency)` | | | |

`slug`: lowercase, non-alphanumerics → `-`, trimmed. "All models" (slug `all-models` or id
ending in `-all-models`) is never a scoped window.

`plan`: from credentials `subscriptionType` (`pro`, `max`, `team`, `enterprise`) refined by
`rateLimitTier` (`default_claude_max_5x` → `max_5x`, `default_claude_max_20x` →
`max_20x`). Not available when only an access token was pasted → `null`.

### 1.4 Token refresh (OWNED credentials only) [confirmed]

```
POST https://platform.claude.com/v1/oauth/token
Content-Type: application/json
Accept: application/json

{ "grant_type": "refresh_token",
  "refresh_token": "<refreshToken>",
  "client_id": "9d1c250a-e61b-44d9-88ed-5944d1962f5e" }
```

- `client_id` is Claude Code's public OAuth client id (PKCE public client; not a secret).
  Keep it as an overridable constant.
- CodexBar sends the same parameters `application/x-www-form-urlencoded`; claude-pulse sends
  JSON. Both are accepted today. Implement JSON; on `415`/`400 unsupported_grant_type`
  retry once form-encoded.
- Legacy host `https://console.anthropic.com/v1/oauth/token` was used by older clients
  (console → platform migration). Keep it as a fallback constant only. [uncertain whether it
  still answers]
- Response: `{ "access_token", "refresh_token"?, "expires_in": 28800, "token_type": "Bearer", "scope"? }`.
  **Refresh tokens rotate**: persist the returned `refresh_token` (keep the old one only if
  the field is absent). `expiresAt = now + expires_in`.
- Refresh proactively when `expiresAt - now < 5 min`, and reactively once on 401.
- Failure classification: `400`/`401` with `error = invalid_grant` → terminal
  (`AUTH_EXPIRED`, stop retrying until user re-auths); `429`/`5xx`/network → transient.
  Never store the error body.

### 1.5 Own login (PKCE, manual code) — gives the phone/collector an independent refresh token [likely]

Used by claude-pulse-android; mirrors Claude Code's "paste the code" login:

1. Generate `code_verifier` (32 random bytes, base64url), `code_challenge = b64url(SHA256(verifier))`, `state` (random).
2. Open in browser:
   ```
   https://claude.com/cai/oauth/authorize?code=true
     &client_id=9d1c250a-e61b-44d9-88ed-5944d1962f5e
     &response_type=code
     &redirect_uri=https://platform.claude.com/oauth/code/callback
     &scope=user:profile%20user:inference
     &code_challenge=<challenge>&code_challenge_method=S256&state=<state>
   ```
3. User signs in; the callback page shows `CODE#STATE`; user pastes it into the app.
4. Exchange:
   ```
   POST https://platform.claude.com/v1/oauth/token   (JSON)
   { "grant_type":"authorization_code", "code":"<CODE>", "redirect_uri":"https://platform.claude.com/oauth/code/callback",
     "client_id":"9d1c250a-...", "code_verifier":"<verifier>", "state":"<STATE>" }
   ```
5. Store as **OWNED**. Must include scope `user:profile` (required for usage).

This is the **recommended direct-mode setup** for Claude: it avoids copying Claude Code's own
refresh token (whose rotation would log Claude Code out on the Mac, or vice-versa).

### 1.6 Risks (Claude)

- Undocumented endpoint, beta header may change; Anthropic may restrict OAuth tokens to
  first-party clients (they already restrict *inference* with subscription tokens).
- Aggressive 429s on the usage endpoint.
- Using Claude Code's public client id from a third-party app may violate the consumer ToS
  spirit; keep the feature clearly labelled "unofficial".
- Keychain ACL is reset when Claude Code rewrites the item → collector loses access until
  re-granted.

---

## 2. OpenAI Codex (ChatGPT plan)

Sources: `openai/codex` `codex-rs/backend-client/src/client.rs` (usage path),
`codex-rs/codex-backend-openapi-models/src/models/{rate_limit_status_payload,rate_limit_status_details,rate_limit_window_snapshot,additional_rate_limit_details,credit_status_details}.rs`,
`codex-rs/login/src/auth/manager.rs` (refresh URL + client id), `codex-rs/login/src/oauth/client.rs`
(refresh body), `codex-rs/login/src/token_data.rs` (JWT claims); `steipete/CodexBar`
`docs/codex.md`, `docs/codex-oauth.md`. **[confirmed]** for everything in 2.1–2.4.

### 2.1 Credentials — `~/.codex/auth.json` (`$CODEX_HOME/auth.json`)

```json
{
  "OPENAI_API_KEY": null,
  "tokens": {
    "id_token": "eyJhbGciOi...FAKE",
    "access_token": "eyJhbGciOi...FAKE",
    "refresh_token": "rt_FAKEFAKEFAKE",
    "account_id": "00000000-0000-0000-0000-000000000000"
  },
  "last_refresh": "2026-11-30T12:34:56Z"
}
```

- `access_token` is a JWT; its `exp` claim gives the expiry (decode the payload base64url,
  no signature check needed for scheduling). Codex CLI refreshes when `exp` is within 5 min
  or `last_refresh` is older than **8 days**.
- `id_token` JWT claim `https://api.openai.com/auth` contains `chatgpt_account_id` and
  `chatgpt_plan_type` → use as fallback for `account_id` and `plan`.
- If `tokens` is null and `OPENAI_API_KEY` is set, the user uses an API key → no ChatGPT
  quota → `AUTH_MISSING` code `api_key_mode`.

Importer: whole `auth.json`, or the `tokens` object, or a bare access token + account id
fields in the paste form.

### 2.2 Usage endpoint

```
GET https://chatgpt.com/backend-api/wham/usage
Authorization: Bearer <access_token>
ChatGPT-Account-Id: <account_id>        (omit if unknown)
Accept: application/json
User-Agent: codex-cli                   (what codex-rs sends by default; keep as constant)
```

- If a user configures a custom base URL without `/backend-api`, codex-rs uses
  `{base}/api/codex/usage` instead (`PathStyle::CodexApi`). We only support the default.
- `401` → expired/invalid; `403` possible for workspace issues; `429` → back off.
- Polling: every 5–15 min is fine (the CLI calls it on demand).

Response (`RateLimitStatusPayload`, anonymized):

```json
{
  "plan_type": "pro",
  "rate_limit": {
    "allowed": true,
    "limit_reached": false,
    "primary_window":   { "used_percent": 23, "limit_window_seconds": 18000,  "reset_after_seconds": 7200,   "reset_at": 1764870000 },
    "secondary_window": { "used_percent": 41, "limit_window_seconds": 604800, "reset_after_seconds": 345600, "reset_at": 1765200000 }
  },
  "credits": { "has_credits": false, "unlimited": false, "balance": "0", "approx_local_messages": null, "approx_cloud_messages": null },
  "spend_control": null,
  "additional_rate_limits": [
    { "limit_name": "GPT-5-Codex-Spark", "metered_feature": "codex_spark",
      "rate_limit": { "allowed": true, "limit_reached": false,
        "primary_window":   { "used_percent": 5, "limit_window_seconds": 18000,  "reset_after_seconds": 9000,   "reset_at": 1764871800 },
        "secondary_window": { "used_percent": 2, "limit_window_seconds": 604800, "reset_after_seconds": 400000, "reset_at": 1765254400 } } }
  ],
  "rate_limit_reached_type": null
}
```

Field semantics:
- `used_percent`: integer **0–100**. `reset_at`: **epoch seconds**. `reset_after_seconds`:
  relative. `limit_window_seconds`: window length (18000 = 5 h, 604800 = 7 d, 2592000 = 30 d
  for some plans).
- `rate_limit`, windows, `credits`, `additional_rate_limits` can each be absent **or null**.
- `credits.balance` is a **string** decimal in codex-rs (`Option<String>`); older clients
  showed a number → accept both.
- `plan_type` enum (codex-rs, 2026-12): `guest, free, go, plus, pro, prolite, promax,
  free_workspace, team, self_serve_business_prolite, self_serve_business_usage_based,
  business, ent26, enterprise_cbp_automation, enterprise_cbp_usage_based, education,
  quorum, k12, enterprise, edu, edu_plus, edu_pro, sci, sci_plus, unknown` → store as raw
  lowercase string; never fail on unknown.
- `rate_limit_reached_type.type`: `rate_limit_reached`, `workspace_owner_credits_depleted`,
  `workspace_member_credits_depleted`, `workspace_owner_usage_limit_reached`,
  `workspace_member_usage_limit_reached`, `unknown`.

### 2.3 Mapping → normalized model

Window kind is derived from `limit_window_seconds`, **not** from primary/secondary position:
`≤ 6 h` → SESSION, `6–8 d` → WEEKLY, `28–31 d` → MONTHLY, else OTHER.

| Upstream | `QuotaWindow.id` | kind | label |
|---|---|---|---|
| `rate_limit.primary_window` | `primary` | by duration (usually SESSION) | `5h` / `Week` / `Month` / `<n>h` |
| `rate_limit.secondary_window` | `secondary` | by duration (usually WEEKLY) | same rule |
| `additional_rate_limits[i].rate_limit.primary_window` | `extra:<slug(metered_feature ?: limit_name)>:primary` | if SESSION by duration → SESSION else WEEKLY_SCOPED/OTHER | `<limit_name> 5h` |
| `additional_rate_limits[i].rate_limit.secondary_window` | `extra:<slug>:secondary` | WEEKLY_SCOPED when 7 d | `<limit_name> week` |

- `usedPercent = used_percent.clamp(0,100)`, `resetsAt = Instant.fromEpochSeconds(reset_at)`
  (if `reset_at` missing but `reset_after_seconds` present: `fetchedAt + reset_after_seconds`),
  `windowSeconds = limit_window_seconds`, `limitReached = rate_limit.limit_reached`,
  `scope = limit_name` for additional limits.
- `plan = plan_type`.
- `credits` → `Credits(unlimited, balance = balance?.toDoubleOrNull(), currency = null)`
  only if `has_credits || unlimited`.
- `rate_limit_reached_type` present → keep in `QuotaError(code = "limit:<type>")` while
  status stays `OK` (it is informational).

### 2.4 Token refresh (OWNED credentials only)

```
POST https://auth.openai.com/oauth/token
Content-Type: application/json

{ "grant_type": "refresh_token",
  "client_id": "app_EMoamEEZ73f0CkXaXp7hrann",
  "refresh_token": "<refresh_token>" }
```

- `client_id` = Codex CLI's public client (`codex-rs/login/src/auth/manager.rs`, `CLIENT_ID`).
  codex-rs sends JSON (`TokenEncoding::Json`), optional extra `refresh_reason`, timeout 45 s.
- Response: `{ "id_token"?, "access_token"?, "refresh_token"? }` (all optional; keep old
  values for absent fields). Recompute expiry from the new access token's JWT `exp`.
- **Rotation**: the old refresh token becomes invalid. Errors codex-rs maps to permanent:
  `401`, or `400` with `error = invalid_grant`, or messages "refresh token has expired /
  was already used / was revoked" → `AUTH_EXPIRED`.
- Consequence: if the phone refreshes a token copied from the Mac, the Codex CLI on the Mac
  will fail its next refresh ("refresh token was already used") and the user must
  `codex login` again. Therefore the Codex direct-mode paste flow offers two modes:
  - **Read-only (default, BORROWED-like)**: use the pasted access token until its JWT `exp`
    (typically several days), never refresh; then show "Re-paste token".
  - **Take ownership (OWNED)**: refresh on the phone; explicit warning that the Mac's Codex
    CLI login will be invalidated. Best combined with a *separate* `codex login` dedicated to
    the phone (log in on the Mac with `CODEX_HOME=/tmp/aqw-codex codex login`, paste that
    `auth.json`, then delete the folder) → two independent token families.
- Future [uncertain]: codex-rs implements an RFC 8628 **device-code** flow
  (`codex-rs/login/src/oauth/device.rs`, `codex login --device-auth`); the phone could run it
  natively with the same client id to get its own tokens. Endpoint URLs are discovered at
  runtime by codex-rs and were not pinned in this research — investigate before building.

### 2.5 Risks (Codex)

- `chatgpt.com/backend-api` is behind Cloudflare; non-CLI user agents/TLS fingerprints could
  be challenged in the future (today OkHttp with `User-Agent: codex-cli` works per community
  clients).
- Workspace accounts: wrong/missing `ChatGPT-Account-Id` returns another workspace's or no
  data.
- Refresh-token rotation conflicts (see 2.4).

---

## 3. Common HTTP rules for all providers

- Timeouts: connect 10 s, read 20 s, call 30 s.
- No automatic redirects for requests carrying `Authorization` (OkHttp
  `followRedirects(false)` on the provider client).
- `Retry-After`: integer seconds or RFC 1123 date.
- Per-agent `Mutex` around refresh; per-agent "blocked until" after 429 persisted in the
  snapshot store so WorkManager runs skip it.

---

## 4. opencode (future provider) — research notes

opencode (`sst/opencode`, opencode.ai) is a multi-provider agent; it has **no quota of its
own** except for opencode's paid gateways:

1. **opencode used with Anthropic / OpenAI subscriptions** — opencode stores provider logins
   in `~/.local/share/opencode/auth.json` (`$XDG_DATA_HOME/opencode/auth.json`; newer
   versions also in the SQLite db `~/.local/share/opencode/opencode.db`). Entries such as
   `"anthropic": {"type":"oauth","access":"…","refresh":"…","expires":…}` and
   `"openai": {"type":"oauth", …}`. Those are the *same* Claude / ChatGPT accounts → **reuse
   the existing `claude` / `codex` providers** with an additional BORROWED
   `CredentialLocator` in the collector (`OpencodeAuthLocator`), not a new provider. CodexBar
   does exactly this ("External Codex OAuth sources", read-only, stale ⇒ fail closed). The
   quota shown is the account's quota, regardless of which client consumed it.
2. **OpenCode Go / Zen subscription** (opencode's own plan) → a real new provider
   `AgentId("opencode")`:
   - API: `GET https://opencode.ai/zen/go/v1/usage` with the opencode API key
     (`OPENCODE_API_KEY` or the CLI login). Response reports
     `usage.rolling/weekly/monthly.percent` (0–100) plus reset seconds
     (`rollingUsage.usagePercent`, `rollingUsage.resetInSec`, `weeklyUsage.*`). [likely —
     from CodexBar `docs/opencode.md`, `docs/opencodego.md`]
   - Mapping: rolling 5 h → `session` (SESSION), weekly → `weekly`, monthly → `monthly`;
     `resetsAt = fetchedAt + resetInSec`.
   - Console alternative (cookie auth, not suitable for the phone):
     `GET https://opencode.ai/console/api/go/status` with `x-org-id`; meters in micro-cents.
   - Credentials: API key (simple `Secret`, no refresh) → `CredentialSpec` with one field.
3. Plan: implement 1 (locator only) when the collector is stable; implement 2 as
   `:providers:opencode` following ARCHITECTURE §5.1 after re-verifying the endpoint.

Other future agents (notes only): **Gemini CLI** (Google OAuth in `~/.gemini/oauth_creds.json`;
quota via Code Assist `loadCodeAssist`/`retrieveUserQuota` endpoints — to research);
**GitHub Copilot** (`GET https://api.github.com/copilot_internal/user` with a Copilot token,
returns `quota_snapshots` for premium requests — to research).
