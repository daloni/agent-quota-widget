package dev.daloni.aqw.datasource.direct

import android.content.Context
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.dataStoreFile
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeystoreKmsClient
import com.google.crypto.tink.integration.android.SharedPrefKeysetReader
import com.google.crypto.tink.integration.android.SharedPrefKeysetWriter
import dev.daloni.aqw.model.AgentId
import dev.daloni.aqw.model.AqwJson
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.GeneralSecurityException
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString

class TinkCredentialVault(context: Context) : CredentialVault {
    private val app = context.applicationContext
    private val lock = Mutex()
    private var primitive: Aead? = null
    private val store = DataStoreFactory.create(serializer = ByteArraySerializer) {
        app.dataStoreFile("credentials.pb")
    }

    override suspend fun read(agentId: AgentId): StoredCredential? = secured {
        val ciphertext = entries(store.data.first())[agentId.value] ?: return@secured null
        val plaintext = aead().decrypt(Base64.getDecoder().decode(ciphertext), aad(agentId))
        try {
            AqwJson.decodeFromString<StoredCredential>(plaintext.decodeToString())
        } finally {
            plaintext.fill(0)
        }
    }

    override suspend fun write(agentId: AgentId, value: StoredCredential) = secured {
        val plaintext = AqwJson.encodeToString(value).encodeToByteArray()
        val ciphertext = try {
            Base64.getEncoder().encodeToString(aead().encrypt(plaintext, aad(agentId)))
        } finally {
            plaintext.fill(0)
        }
        store.updateData { bytes -> encode(entries(bytes) + (agentId.value to ciphertext)) }
        Unit
    }

    override suspend fun delete(agentId: AgentId) = secured {
        store.updateData { bytes -> encode(entries(bytes) - agentId.value) }
        Unit
    }

    override suspend fun list(): Set<AgentId> = secured {
        entries(store.data.first()).keys.map(::AgentId).toSet()
    }

    override suspend fun clear() = secured {
        store.updateData { byteArrayOf() }
        Unit
    }

    private suspend fun aead(): Aead {
        primitive?.let { return it }
        val hasKeyset = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains(KEYSET)
        if (!hasKeyset && entries(store.data.first()).isNotEmpty()) {
            throw GeneralSecurityException("Missing keyset")
        }
        AeadConfig.register()
        val keyset = try {
            val uri = "android-keystore://$MASTER"
            if (hasKeyset) {
                val master = AndroidKeystoreKmsClient().getAead(uri)
                KeysetHandle.read(SharedPrefKeysetReader(app, KEYSET, PREFS), master)
            } else {
                val master = AndroidKeystoreKmsClient.getOrGenerateNewAeadKey(uri)
                KeysetHandle.generateNew(KeyTemplates.get("AES256_GCM")).also {
                    it.write(SharedPrefKeysetWriter(app, KEYSET, PREFS), master)
                }
            }
        } catch (_: IOException) {
            throw GeneralSecurityException("Stored keyset is unavailable")
        }
        return keyset.getPrimitive(RegistryConfiguration.get(), Aead::class.java).also { primitive = it }
    }

    private suspend fun <T> secured(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                block()
            } catch (_: GeneralSecurityException) {
                clearLostCredentials()
            } catch (_: SerializationException) {
                clearLostCredentials()
            }
        }
    }

    private suspend fun clearLostCredentials(): Nothing {
        primitive = null
        store.updateData { byteArrayOf() }
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEYSET).commit()
        throw CredentialsLostException()
    }

    private fun entries(bytes: ByteArray): Map<String, String> =
        if (bytes.isEmpty()) emptyMap() else AqwJson.decodeFromString(bytes.decodeToString())

    private fun encode(entries: Map<String, String>) = AqwJson.encodeToString(entries).encodeToByteArray()
    private fun aad(id: AgentId) = "aqw-vault-v1:${id.value}".encodeToByteArray()

    private object ByteArraySerializer : Serializer<ByteArray> {
        override val defaultValue: ByteArray get() = byteArrayOf()
        override suspend fun readFrom(input: InputStream) = input.readBytes()
        override suspend fun writeTo(t: ByteArray, output: OutputStream) = output.write(t)
    }

    private companion object {
        const val KEYSET = "aqw_keyset"
        const val PREFS = "aqw_keyset_prefs"
        const val MASTER = "aqw_master_key"
    }
}
