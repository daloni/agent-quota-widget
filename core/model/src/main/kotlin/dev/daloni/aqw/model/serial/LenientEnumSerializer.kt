package dev.daloni.aqw.model.serial

import dev.daloni.aqw.model.QuotaStatus
import dev.daloni.aqw.model.WindowKind
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

abstract class LenientEnumSerializer<T : Enum<T>>(
    type: Class<T>,
    entries: Iterable<T>,
    private val fallback: T,
) : KSerializer<T> {
    private val names = entries.associateWith { entry ->
        requireNotNull(type.getField(entry.name).getAnnotation(SerialName::class.java)).value
    }
    private val values = names.entries.associate { (value, name) -> name to value }
    override val descriptor = PrimitiveSerialDescriptor(type.name, PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: T) = encoder.encodeString(names.getValue(value))
    override fun deserialize(decoder: Decoder): T = values[decoder.decodeString()] ?: fallback
}

object QuotaStatusSerializer :
    LenientEnumSerializer<QuotaStatus>(QuotaStatus::class.java, QuotaStatus.entries, QuotaStatus.UNKNOWN)

object WindowKindSerializer :
    LenientEnumSerializer<WindowKind>(WindowKind::class.java, WindowKind.entries, WindowKind.OTHER)
