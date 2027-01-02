package org.wifformat.wifyarn

import org.wifformat.json.readVersioned
import org.wifformat.json.wifJson

/**
 * Reads and writes yarn collections (`.wifyarn` files). They are UTF-8 JSON.
 *
 * The format is a proposal, and may still change.
 */
public object WifYarn {
    /**
     * The version that this library writes. It can read any version with the same number before the dot: a later
     * one, such as 1.1, has only added things that are safe to ignore.
     */
    public const val VERSION: String = "1.0"

    /** The address of the schema for the files that this library writes. */
    internal const val SCHEMA: String = "https://developer.wif-format.org/yarns/v1/wifyarn.schema.json"

    /**
     * Reads a yarn collection. A field this library does not know is ignored. This does not check that every
     * mill and color id is listed.
     *
     * @throws WifYarnException if [text] is not a yarn collection
     */
    @Throws(WifYarnException::class)
    public fun read(text: String): YarnCollection =
        wifJson.readVersioned(text, "wifYarns", VERSION, "a yarn collection", YarnCollection.serializer(), ::WifYarnException)

    /**
     * The text of a `.wifyarn` file. Its `$schema` and `wifYarns` are always the ones for the version that this
     * library writes, whatever [collection] has. A yarn count with an unknown system is left out, because the
     * system's own word was not kept.
     */
    public fun write(collection: YarnCollection): String {
        val colorLists = collection.colorLists.map { list -> list.copy(yarns = list.yarns.map(::withoutUnknownCount)) }
        val written = collection.copy(schema = SCHEMA, wifYarns = VERSION, colorLists = colorLists)
        return wifJson.encodeToString(YarnCollection.serializer(), written)
    }

    private fun withoutUnknownCount(yarn: CollectionYarn): CollectionYarn =
        if (yarn.count?.system == CountSystem.UNKNOWN) yarn.copy(count = null) else yarn
}

/** A file could not be read. */
public class WifYarnException internal constructor(message: String, cause: Throwable? = null) : Exception(message, cause)
