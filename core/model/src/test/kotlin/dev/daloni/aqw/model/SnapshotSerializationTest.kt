package dev.daloni.aqw.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.encodeToString

class SnapshotSerializationTest {
    @Test
    fun roundTrip() {
        val snapshot = read("snapshot-v1-example.json")
        val encoded = AqwJson.encodeToString(snapshot)
        assertTrue(encoded.contains("2026-12-04T18:00:05Z"))
        assertEquals(snapshot, AqwJson.decodeFromString(encoded))
    }

    @Test
    fun readsFutureFieldsAndEnums() {
        val first = read("snapshot-v1-future.json").agents.first()
        assertEquals(QuotaStatus.UNKNOWN, first.status)
        assertEquals(WindowKind.OTHER, first.windows.first().kind)
    }

    private fun read(file: String): QuotaSnapshot =
        AqwJson.decodeFromString(checkNotNull(javaClass.getResource("/$file")).readText())
}
