package dev.daloni.aqw.snapshot

import dev.daloni.aqw.model.AqwJson
import dev.daloni.aqw.model.QuotaSnapshot
import dev.daloni.aqw.model.SNAPSHOT_SCHEMA_VERSION
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

sealed interface DecodeResult {
    data class Plain(val snapshot: QuotaSnapshot) : DecodeResult
    data class Envelope(val envelope: SnapshotEnvelope) : DecodeResult
    data class UnsupportedVersion(val version: Int) : DecodeResult
    data object Invalid : DecodeResult
}

@Serializable
class SnapshotEnvelope(
    val aqw_envelope: Int = 1,
    val alg: String = "A256GCM",
    val kid: String,
    val nonce: String,
    val ciphertext: String,
) {
    internal fun isValid(): Boolean = aqw_envelope == 1 && alg == "A256GCM" &&
        kid.length in 1..32 && nonce.length == 16 && base64Url.matches(nonce) &&
        ciphertext.length >= 22 && base64Url.matches(ciphertext)

    companion object {
        private val base64Url = Regex("[A-Za-z0-9_-]+")
    }
}

object SnapshotCodec {
    fun encode(snapshot: QuotaSnapshot): ByteArray {
        require(snapshot.schemaVersion == SNAPSHOT_SCHEMA_VERSION)
        return AqwJson.encodeToString(snapshot).encodeToByteArray()
    }

    fun encode(envelope: SnapshotEnvelope): ByteArray {
        require(envelope.isValid())
        return AqwJson.encodeToString(envelope).encodeToByteArray()
    }

    fun decode(bytes: ByteArray): DecodeResult = try {
        val data = AqwJson.parseToJsonElement(bytes.decodeToString(throwOnInvalidSequence = true)).jsonObject
        if ("aqw_envelope" in data) {
            val envelope = AqwJson.decodeFromJsonElement<SnapshotEnvelope>(data)
            if (envelope.isValid() && data.keys == envelopeFields) DecodeResult.Envelope(envelope) else DecodeResult.Invalid
        } else {
            val version = (data["schema_version"] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
            when (version) {
                null -> DecodeResult.Invalid
                SNAPSHOT_SCHEMA_VERSION -> DecodeResult.Plain(AqwJson.decodeFromJsonElement(data))
                else -> DecodeResult.UnsupportedVersion(version)
            }
        }
    } catch (_: Exception) {
        DecodeResult.Invalid
    }

    private val envelopeFields = setOf("aqw_envelope", "alg", "kid", "nonce", "ciphertext")
}
