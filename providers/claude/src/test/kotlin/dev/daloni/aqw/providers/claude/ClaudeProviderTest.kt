package dev.daloni.aqw.providers.claude

import dev.daloni.aqw.model.*
import dev.daloni.aqw.provider.*
import dev.daloni.aqw.provider.testing.FakeTransport
import kotlin.test.*
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest

class ClaudeProviderTest {
    private val now = Instant.parse("2026-12-04T18:00:00Z")
    private val provider = ClaudeProvider()
    private val http = FakeTransport()
    private val log = object : SafeLogger {
        override fun debug(msg: String) = Unit
        override fun warn(msg: String, t: Throwable?) = Unit
    }

    @Test
    fun mapsFixtures() {
        val full = quota("usage_full")
        assertEquals(listOf("session", "weekly", "weekly:opus"), full.windows.map { it.id })
        assertEquals(listOf(37.0, 61.0, 12.0), full.windows.map { it.usedPercent })
        assertNull(full.credits)
        assertEquals("max_20x", full.plan)
        assertEquals(listOf("session", "weekly", "weekly:sonnet"), quota("usage_flat_only").windows.map { it.id })
        assertEquals(listOf("weekly:fable"), quota("usage_limits_scoped_new_model").windows.map { it.id })
        assertEquals("no_limits", quota("usage_free_plan").error?.code)
        assertEquals(QuotaStatus.OK, quota("usage_free_plan").status)
        val valid = quota("usage_nulls_and_garbage").windows.single()
        assertEquals("weekly:sonnet", valid.id)
        assertEquals(Instant.parse("2026-12-04T19:00:00.000123Z"), valid.resetsAt)
        assertEquals(Credits(currency = "USD", used = 5.0, limit = 20.0), quota("usage_extra_enabled").credits)
    }

    @Test
    fun refreshesOwnedOnceAndPersistsRotation() = runTest {
        val handle = handle(CredentialOwnership.OWNED)
        http.enqueue(401) { request ->
            request.method == "GET" && request.url == ClaudeApi.USAGE_URL &&
                request.headers["anthropic-beta"] == ClaudeApi.BETA &&
                request.headers["Authorization"] == "Bearer FAKE-original"
        }
        http.enqueue(200, fixture("token_refresh_ok")) { request ->
            val body = request.body?.decodeToString().orEmpty()
            request.method == "POST" && request.url == ClaudeApi.TOKEN_URL &&
                request.contentType == "application/json" &&
                body.contains(ClaudeApi.CLIENT_ID) && body.contains("refresh_token")
        }
        http.enqueue(200, fixture("usage_full")) { it.headers["Authorization"] == "Bearer FAKE-new-access" }
        assertEquals(QuotaStatus.OK, provider.fetchQuota(context(handle)).status)
        assertEquals(3, http.requests.size)
        assertTrue(handle.read()?.refreshToken == Secret("FAKE-new-refresh"))
    }

    @Test
    fun borrowed401NeverRefreshes() = runTest {
        val handle = handle(CredentialOwnership.BORROWED)
        val original = handle.read()
        http.enqueue(401)
        assertEquals(QuotaStatus.AUTH_EXPIRED, provider.fetchQuota(context(handle)).status)
        assertEquals(listOf("GET"), http.requests.map { it.method })
        assertTrue(original == handle.read())
    }

    @Test
    fun expiredBorrowedMakesNoRequests() = runTest {
        val result = provider.fetchQuota(context(handle(CredentialOwnership.BORROWED, now)))
        assertEquals("borrowed_token_expired", result.error?.code)
        assertTrue(http.requests.isEmpty())
    }

    @Test
    fun mapsInvalidGrantRateLimitScopeAndMalformedJson() = runTest {
        val owned = handle(CredentialOwnership.OWNED, now)
        http.enqueue(400, fixture("token_refresh_invalid_grant"))
        assertEquals("invalid_grant", provider.fetchQuota(context(owned)).error?.code)
        val borrowed = handle(CredentialOwnership.BORROWED)
        http.enqueue(429, fixture("error_429"), mapOf("Retry-After" to listOf("120")))
        assertEquals(Instant.parse("2026-12-04T18:02:00Z"), provider.fetchQuota(context(borrowed)).error?.retryAfter)
        http.enqueue(403, fixture("error_403_scope"))
        assertEquals("scope_missing", provider.fetchQuota(context(borrowed)).error?.code)
        http.enqueue(200, "{")
        assertEquals("parse", provider.fetchQuota(context(borrowed)).error?.code)
    }

    @Test
    fun importsOnlyRecognizedCredentialShapes() {
        assertTrue(ClaudeImporters.import(fixture("credentials_file"))?.accessToken == Secret("FAKE-access"))
        assertTrue(ClaudeImporters.import("""{"accessToken":"FAKE-inner"}""")?.accessToken == Secret("FAKE-inner"))
        assertNotNull(ClaudeImporters.import("sk-ant-oat01-FAKE"))
        assertNotNull(ClaudeImporters.import("sk-ant-ort01-FAKE"))
        assertNull(ClaudeImporters.import(fixture("credentials_mcp_only")))
        assertNull(ClaudeImporters.import("random text"))
    }

    @Test
    fun pkceBuildsChallengeAndRejectsMismatchedState() = runTest {
        val login = ClaudePkceLogin(http)
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        val url = login.buildAuthorizeUrl(verifier, "FAKE-state")
        assertTrue(url.contains("code_challenge=E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"))
        assertTrue(url.contains("scope=user%3Aprofile%20user%3Ainference"))
        assertFailsWith<IllegalArgumentException> { login.exchange(login.begin(), "CODE#wrong") }
        assertTrue(http.requests.isEmpty())
    }

    private fun context(handle: CredentialHandle) = ProviderContext(http, handle, object : Clock { override fun now() = now }, log)

    private fun handle(ownership: CredentialOwnership, expiry: Instant? = null) =
        InMemoryCredentialHandle(ownership, ProviderCredentials(Secret("FAKE-original"), Secret("FAKE-refresh"), expiry))

    private fun quota(name: String): AgentQuota = AqwJson.decodeFromString<ClaudeUsageDto>(fixture(name))
        .toQuota(mapOf("rate_limit_tier" to "default_claude_max_20x"), now)

    private fun fixture(name: String) = checkNotNull(javaClass.getResource("/fixtures/claude/$name.json")).readText()
}
