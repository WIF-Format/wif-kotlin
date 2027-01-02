package org.wifformat.wif2

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * Reads one word from a list of words, and gives [unknown] for a word that is not in the list. Without this, a
 * word added in a later version would keep an older program from opening the file at all.
 *
 * Use it only where the cloth is woven the same whatever the word is. An unknown unit or shed must stop the
 * reader, because the cloth would come out wrong.
 */
internal open class WordOrUnknown<T : Enum<T>>(
    words: KSerializer<T>,
    private val values: List<T>,
    private val unknown: T,
) : KSerializer<T> {
    /** The words as they are in the file, in the same order as [values]. */
    private val names = values.indices.map(words.descriptor::getElementName)

    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor(words.descriptor.serialName + ".orUnknown", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): T =
        values.getOrElse(names.indexOf(decoder.decodeString())) { unknown }

    override fun serialize(encoder: Encoder, value: T): Unit = encoder.encodeString(names[value.ordinal])
}

internal object WeaveTypeOrUnknown :
    WordOrUnknown<WeaveType>(WeaveType.serializer(), WeaveType.entries, WeaveType.UNKNOWN)
