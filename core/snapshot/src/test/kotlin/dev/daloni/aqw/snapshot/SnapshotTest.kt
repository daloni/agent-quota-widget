package dev.daloni.aqw.snapshot

import com.fasterxml.jackson.databind.ObjectMapper
import com.networknt.schema.JsonSchemaFactory
import com.networknt.schema.SpecVersion
import dev.daloni.aqw.http.HostAllowList
import dev.daloni.aqw.http.OkHttpTransport
import dev.daloni.aqw.provider.*
import dev.daloni.aqw.snapshot.gist.*
import dev.daloni.aqw.snapshot.ntfy.NtfyReader
import java.security.GeneralSecurityException
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.test.*
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer

class SnapshotTest {
    private val jackson = ObjectMapper()
    private val schemaJson = jackson.readTree(resource("snapshot.schema.json"))

    @Test
    fun encodedSnapshotAndEnvelopeValidateAgainstSchema() {
        val schema = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012).getSchema(schemaJson)
        val example = schemaJson["examples"][0].toString().encodeToByteArray()
        val snapshot = assertIs<DecodeResult.Plain>(SnapshotCodec.decode(example)).snapshot
        val plain = SnapshotCodec.encode(snapshot)
        assertTrue(schema.validate(jackson.readTree(plain)).isEmpty())
        assertEquals(snapshot, assertIs<DecodeResult.Plain>(SnapshotCodec.decode(plain)).snapshot)
        val envelope = SnapshotCodec.encode(SnapshotCrypto.encrypt(plain, SnapshotCrypto.newKey()))
        assertTrue(schema.validate(jackson.readTree(envelope)).isEmpty())
        assertIs<DecodeResult.Envelope>(SnapshotCodec.decode(envelope))
        assertEquals(DecodeResult.UnsupportedVersion(2), SnapshotCodec.decode("""{"schema_version":2}""".encodeToByteArray()))
        assertEquals(DecodeResult.Invalid, SnapshotCodec.decode("""{"schema_version":"1"}""".encodeToByteArray()))
    }

    @Test
    fun cryptoAuthenticatesContentKeyAndAad() {
        val key = SnapshotCrypto.newKey()
        val content = "synthetic input".encodeToByteArray()
        val env = SnapshotCrypto.encrypt(content, key)
        assertContentEquals(content, SnapshotCrypto.decrypt(env, key))
        assertContentEquals(key, SnapshotCrypto.decodeKey(SnapshotCrypto.encodeKey(key)))
        assertFailsWith<GeneralSecurityException> { SnapshotCrypto.decrypt(env, SnapshotCrypto.newKey()) }
        val decode = Base64.getUrlDecoder()
        val encode = Base64.getUrlEncoder().withoutPadding()
        val tampered = decode.decode(env.ciphertext)
        tampered[0] = (tampered[0].toInt() xor 1).toByte()
        assertFailsWith<GeneralSecurityException> {
            SnapshotCrypto.decrypt(SnapshotEnvelope(kid = env.kid, nonce = env.nonce, ciphertext = encode.encodeToString(tampered)), key)
        }

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, decode.decode(env.nonce)))
        cipher.updateAAD("incorrect".encodeToByteArray())
        val wrongAad = SnapshotEnvelope(kid = env.kid, nonce = env.nonce, ciphertext = encode.encodeToString(cipher.doFinal(content)))
        assertFailsWith<GeneralSecurityException> { SnapshotCrypto.decrypt(wrongAad, key) }
        assertEquals(1000, List(1000) { SnapshotCrypto.encrypt(content, key).nonce }.toSet().size)
    }

    @Test
    fun gistPatchAndConditionalReadAndTruncatedFallback() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val base = server.url("/").toString().trimEnd('/')
            val http = OkHttpTransport(HostAllowList(setOf(server.url("/").host), allowCleartext = true))
            val sink = GistSink(http, Secret("FAKE"), "abc", base)
            val reader = GistReader(http, "abc", baseUrl = base)

            server.enqueue(MockResponse.Builder().code(200).build())
            sink.publish("snapshot".encodeToByteArray(), "application/json")
            val patch = server.takeRequest()
            assertEquals("PATCH", patch.method)
            assertEquals("/gists/abc", patch.target)
            assertEquals(jackson.readTree("""{"files":{"aqw-snapshot.json":{"content":"snapshot"}}}"""),
                jackson.readTree(patch.body!!.utf8()))

            server.enqueue(MockResponse.Builder().body(resource("gist_get_response.json")).addHeader("ETag", "tag").build())
            val read = assertIs<ReadResult.Data>(reader.read(null))
            assertEquals("tag", read.etag)
            assertEquals("snapshot", read.bytes.decodeToString())
            assertEquals("application/vnd.github+json", server.takeRequest().headers["Accept"])

            server.enqueue(MockResponse.Builder().code(304).build())
            assertEquals(ReadResult.NotModified, reader.read("tag"))
            assertEquals("tag", server.takeRequest().headers["If-None-Match"])

            server.enqueue(MockResponse.Builder().body(
                """{"files":{"aqw-snapshot.json":{"truncated":true,"raw_url":"$base/raw"}}}"""
            ).build())
            server.enqueue(MockResponse.Builder().body("raw snapshot").build())
            assertEquals("raw snapshot", assertIs<ReadResult.Data>(reader.read(null)).bytes.decodeToString())
            server.takeRequest()
            assertEquals("/raw", server.takeRequest().target)
        }
    }

    @Test
    fun ntfyUsesLatestMessage() = runBlocking {
        val fake = HttpTransport { request ->
            assertEquals("https://ntfy.sh/example/json?poll=1&since=latest", request.url)
            HttpResponse(200, emptyMap(), resource("ntfy_poll.ndjson").encodeToByteArray())
        }
        assertEquals("latest", assertIs<ReadResult.Data>(NtfyReader(fake, "example").read(null)).bytes.decodeToString())
    }

    @Test
    fun pairingRoundTrip() {
        val key = Secret(SnapshotCrypto.encodeKey(SnapshotCrypto.newKey()))
        val targets = listOf(SinkCoordinates.Gist("abc"), SinkCoordinates.Http("https://example.test/a?record=1&x=3"),
            SinkCoordinates.Ntfy("https://example.test/prefix", "aqw-example"))
        for (target in targets) {
            val text = PairingUri(target, key, "k1").format()
            assertTrue(PairingUri.parse(text)?.format() == text)
        }
        assertNull(PairingUri.parse("aqw://pair?v=1&sink=gist&id=abc&id=abc"))
        assertNull(PairingUri.parse("aqw://pair?v=2&sink=gist&id=abc"))
    }

    private fun resource(name: String): String = checkNotNull(javaClass.getResource("/$name")).readText()
}
