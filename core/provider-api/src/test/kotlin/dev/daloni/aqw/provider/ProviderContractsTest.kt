package dev.daloni.aqw.provider

import java.util.Base64
import kotlin.test.*
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest

class ProviderContractsTest {
    @Test
    fun redactsSecretsAndHeaders() {
        assertFalse(Secret("FAKE").toString().contains("FAKE"))
        val text = """
            Authorization: Bearer sk-ant-oat01-FAKE
            ChatGPT-Account-Id: FAKE
            {"refreshToken":"FAKE"}
        """.trimIndent()
        assertFalse(Redactor.redact(text).contains("FAKE"))
        assertFalse(Redactor.redact(text).contains("sk-ant"))
    }

    @Test
    fun parsesRetryAfter() {
        val now = Instant.parse("2026-12-04T18:00:00Z")
        val expected = Instant.parse("2026-12-04T18:02:00Z")
        assertEquals(expected, RetryAfter.parse("120", now))
        assertEquals(expected, RetryAfter.parse("Fri, 4 Dec 2026 18:02:00 GMT", now))
        assertNull(RetryAfter.parse("oops", now))
    }

    @Test
    fun decodesUnsignedExpiry() {
        val payload = Base64.getUrlEncoder().withoutPadding().encodeToString("""{"exp":1764870000}""".encodeToByteArray())
        assertEquals(Instant.fromEpochSeconds(1764870000), Jwt.expOf(Secret("FAKE.$payload.")))
        assertNull(Jwt.decodePayload(Secret("FAKE")))
    }

    @Test
    fun normalizesSlug() {
        assertEquals("codex-spark", slug(" Codex_Spark! "))
    }

    @Test
    fun registryRejectsDuplicateIds() {
        val provider = object : QuotaProvider {
            override val id = dev.daloni.aqw.model.AgentId.CLAUDE
            override val displayName = "Claude Code"
            override val credentialSpec = CredentialSpec(emptyList())
            override suspend fun fetchQuota(ctx: ProviderContext) = authMissing(ctx.clock.now())
        }
        assertSame(provider, ProviderRegistry(listOf(provider))[provider.id])
        assertFailsWith<IllegalArgumentException> { ProviderRegistry(listOf(provider, provider)) }
    }

    @Test
    fun borrowedHandleCannotBeUpdated() = runTest {
        val original = ProviderCredentials(Secret("FAKE-original"))
        val handle = InMemoryCredentialHandle(CredentialOwnership.BORROWED, original)
        assertFailsWith<IllegalStateException> {
            handle.update(ProviderCredentials(Secret("FAKE-replacement")))
        }
        assertEquals(original, handle.read())
    }
}
