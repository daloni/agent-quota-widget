package dev.daloni.aqw.providers.codex

import dev.daloni.aqw.model.*
import dev.daloni.aqw.provider.*
import dev.daloni.aqw.provider.testing.FakeTransport
import java.util.Base64
import kotlin.test.*
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest

class CodexProviderTest {
    private val now = Instant.parse("2026-12-04T18:00:00Z")
    private val provider = CodexProvider()
    private val http = FakeTransport()
    private val log = object : SafeLogger {
        override fun debug(msg: String) = Unit
        override fun warn(msg: String, t: Throwable?) = Unit
    }

    @Test
    fun mapsFixtures() {
        val pro = quota("usage_pro")
        assertEquals("pro", pro.plan)
        assertEquals(listOf(23.0, 41.0), pro.windows.map { it.usedPercent })
        assertEquals(listOf(WindowKind.SESSION, WindowKind.WEEKLY), pro.windows.map { it.kind })
        assertEquals(Instant.fromEpochSeconds(1764870000), pro.windows.first().resetsAt)
        val additional = quota("usage_with_additional")
        val spark = additional.windows.drop(2)
        assertEquals(listOf("extra:codex-spark:primary", "extra:codex-spark:secondary"), spark.map { it.id })
        assertEquals(listOf(WindowKind.SESSION, WindowKind.WEEKLY_SCOPED), spark.map { it.kind })
        assertEquals("GPT-5-Codex-Spark", spark.last().scope)
        assertEquals(12.5, additional.credits?.balance)
        assertEquals(WindowKind.MONTHLY, quota("usage_monthly_window").windows.single().kind)
        assertEquals(Instant.parse("2026-12-04T18:02:00Z"), quota("usage_reset_after_only").windows.single().resetsAt)
        assertEquals("limit:rate_limit_reached", quota("usage_limit_reached").error?.code)
        assertEquals(true, quota("usage_limit_reached").windows.first().limitReached)
        assertEquals("galaxy_brain", quota("usage_unknown_plan").plan)
        assertTrue(quota("usage_nulls").windows.isEmpty())
        assertEquals(QuotaStatus.OK, quota("usage_nulls").status)
    }

    @Test
    fun credentialImporterReadsJwtMetadata() {
        val jwt = fakeJwt("""{"exp":1764870000}""")
        val id = fakeJwt("""{"https://api.openai.com/auth":{"chatgpt_account_id":"example","chatgpt_plan_type":"pro"}}""")
        val file = fixture("auth_json").replace("FAKE-access", jwt).replace("FAKE-id", id)
        val credentials = assertNotNull(CodexImporters.import(file))
        assertEquals("example", credentials.extras["account_id"])
        assertEquals("pro", credentials.extras["plan"])
        assertEquals(Instant.fromEpochSeconds(1764870000), credentials.expiresAt)
        assertNotNull(CodexImporters.import("""{"access_token":"FAKE"}"""))
        assertNull(CodexImporters.import("unrecognized"))
    }

    @Test
    fun ownedRefreshPersistsRotationAndRetries() = runTest {
        val handle = handle(CredentialOwnership.OWNED)
        http.enqueue(401) {
            it.headers[CodexApi.HEADER_ACCOUNT] == "example" &&
                it.headers["User-Agent"] == "codex-cli" && it.url == CodexApi.USAGE_URL
        }
        http.enqueue(200, fixture("refresh_ok")) {
            val text = it.body?.decodeToString().orEmpty()
            it.method == "POST" && it.url == CodexApi.TOKEN_URL && it.contentType == "application/json" &&
                text.contains(CodexApi.CLIENT_ID) && text.contains("grant_type") && text.contains("refresh_token")
        }
        http.enqueue(200, fixture("usage_pro")) { it.headers["Authorization"] == "Bearer FAKE-rotated" }
        assertEquals(QuotaStatus.OK, provider.fetchQuota(context(handle)).status)
        assertEquals(listOf("GET", "POST", "GET"), http.requests.map { it.method })
        assertTrue(handle.read()?.refreshToken == Secret("FAKE-next"))
    }

    @Test
    fun borrowedNeverRefreshesAndApiKeyModeDoesNotQueryQuota() = runTest {
        val borrowed = handle(CredentialOwnership.BORROWED)
        http.enqueue(401)
        assertEquals(QuotaStatus.AUTH_EXPIRED, provider.fetchQuota(context(borrowed)).status)
        val apiKey = InMemoryCredentialHandle(CredentialOwnership.BORROWED, CodexImporters.import(fixture("auth_json_api_key")))
        val missing = provider.fetchQuota(context(apiKey))
        assertEquals(QuotaStatus.AUTH_MISSING, missing.status)
        assertEquals("api_key_mode", missing.error?.code)
        assertEquals(listOf("GET"), http.requests.map { it.method })
    }

    @Test
    fun invalidGrantAndTransientFailures() = runTest {
        val owned = handle(CredentialOwnership.OWNED)
        http.enqueue(401)
        http.enqueue(400, fixture("refresh_invalid_grant"))
        assertEquals("invalid_grant", provider.fetchQuota(context(owned)).error?.code)
        val borrowed = handle(CredentialOwnership.BORROWED)
        http.enqueue(429, headers = mapOf("Retry-After" to listOf("120")))
        assertEquals(Instant.parse("2026-12-04T18:02:00Z"), provider.fetchQuota(context(borrowed)).error?.retryAfter)
        http.enqueue(200, "{")
        assertEquals("parse", provider.fetchQuota(context(borrowed)).error?.code)
    }

    private fun handle(ownership: CredentialOwnership) = InMemoryCredentialHandle(
        ownership, ProviderCredentials(Secret("FAKE-access"), Secret("FAKE-refresh"), extras = mapOf("account_id" to "example"))
    )
    private fun context(handle: CredentialHandle) = ProviderContext(http, handle, object : Clock {
        override fun now() = now
    }, log)
    private fun fixture(name: String) = checkNotNull(javaClass.getResource("/fixtures/codex/$name.json")).readText()
    private fun quota(name: String) =
        AqwJson.decodeFromString<RateLimitStatusPayloadDto>(fixture(name)).toQuota(emptyMap(), now)

    private fun fakeJwt(payload: String): String {
        val base64 = Base64.getUrlEncoder().withoutPadding()
        return base64.encodeToString("""{"alg":"none"}""".encodeToByteArray()) + "." +
            base64.encodeToString(payload.encodeToByteArray()) + "."
    }
}
