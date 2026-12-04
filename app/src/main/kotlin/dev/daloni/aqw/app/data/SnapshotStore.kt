package dev.daloni.aqw.app.data

import android.content.Context
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.dataStoreFile
import dev.daloni.aqw.model.QuotaSnapshot
import dev.daloni.aqw.snapshot.DecodeResult
import dev.daloni.aqw.snapshot.SnapshotCodec
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.flow.Flow

internal interface SnapshotStore {
    val snapshot: Flow<QuotaSnapshot?>
    suspend fun write(snapshot: QuotaSnapshot?)
}

internal class DataStoreSnapshotStore(context: Context) : SnapshotStore {
    private val store = DataStoreFactory.create(serializer = SnapshotSerializer) {
        context.applicationContext.dataStoreFile("snapshot.json")
    }
    override val snapshot = store.data

    override suspend fun write(snapshot: QuotaSnapshot?) {
        store.updateData { snapshot }
    }

    private object SnapshotSerializer : Serializer<QuotaSnapshot?> {
        override val defaultValue: QuotaSnapshot? = null
        override suspend fun readFrom(input: InputStream): QuotaSnapshot? =
            (SnapshotCodec.decode(input.readBytes()) as? DecodeResult.Plain)?.snapshot

        override suspend fun writeTo(t: QuotaSnapshot?, output: OutputStream) {
            output.write(t?.let(SnapshotCodec::encode) ?: byteArrayOf())
        }
    }
}
