package dev.daloni.aqw.snapshot

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object SnapshotCrypto {
    private val random = SecureRandom()
    private val aad = "aqw-snapshot-v1".encodeToByteArray()
    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val decoder = Base64.getUrlDecoder()

    fun newKey(): ByteArray = ByteArray(32).also(random::nextBytes)
    fun encodeKey(key: ByteArray): String = encoder.encodeToString(key.also { require(it.size == 32) })

    fun decodeKey(encoded: String): ByteArray = decoder.decode(encoded).also {
        require(it.size == 32 && encodeKey(it) == encoded) { "Invalid snapshot encryption key" }
    }

    fun encrypt(plaintext: ByteArray, key: ByteArray, kid: String = "k1"): SnapshotEnvelope {
        val nonce = ByteArray(12).also(random::nextBytes)
        val ciphertext = cipher(Cipher.ENCRYPT_MODE, key, nonce).doFinal(plaintext)
        return SnapshotEnvelope(kid = kid, nonce = encoder.encodeToString(nonce),
            ciphertext = encoder.encodeToString(ciphertext)).also { require(it.isValid()) }
    }

    fun decrypt(envelope: SnapshotEnvelope, key: ByteArray): ByteArray {
        require(envelope.isValid())
        return cipher(Cipher.DECRYPT_MODE, key, decoder.decode(envelope.nonce))
            .doFinal(decoder.decode(envelope.ciphertext))
    }

    private fun cipher(mode: Int, key: ByteArray, nonce: ByteArray): Cipher {
        require(key.size == 32 && nonce.size == 12)
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            updateAAD(aad)
        }
    }
}
