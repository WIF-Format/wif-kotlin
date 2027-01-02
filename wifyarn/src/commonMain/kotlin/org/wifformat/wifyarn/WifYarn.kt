package org.wifformat.wifyarn

import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Reads and writes yarn collections (`.wifyarn` files). They are UTF-8 JSON.
 *
 * The format is a proposal, and may still change.
 */
public object WifYarn {
    public const val VERSION: Int = 1

    /** The address of the schema for the files that this library writes. */
    internal const val SCHEMA: String = "https://developer.wif-format.org/yarns/v1/wifyarn.schema.json"

    /** Ignores fields it does not know, as the guide asks. */
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        prettyPrint = true
    }

    /**
     * Reads a yarn collection. A field this library does not know is ignored. This does not check that every
     * mill and color id is listed.
     *
     * @throws WifYarnException if [text] is not a yarn collection
     */
    @Throws(WifYarnException::class)
    public fun read(text: String): YarnCollection =
        read(text, "wifYarns", "a yarn collection", YarnCollection.serializer())

    /**
     * The text of a `.wifyarn` file. Its `$schema` and `wifYarns` are always the ones for the version that this
     * library writes, whatever [collection] has.
     */
    public fun write(collection: YarnCollection): String =
        json.encodeToString(YarnCollection.serializer(), collection.copy(schema = SCHEMA, wifYarns = VERSION))

    private fun <T> read(text: String, versionField: String, what: String, serializer: DeserializationStrategy<T>): T {
        checkDepth(text, what)
        try {
            val root = json.parseToJsonElement(text.removePrefix(BYTE_ORDER_MARK)) as? JsonObject
            val version = root?.get(versionField) as? JsonPrimitive
                ?: throw WifYarnException("This is not $what: it has no \"$versionField\" field")
            if (version.intOrNull != VERSION) {
                throw WifYarnException("This is not $what this library can read: \"$versionField\" is ${version.contentOrNull}, not $VERSION")
            }
            return json.decodeFromJsonElement(serializer, root)
        } catch (e: SerializationException) {
            throw WifYarnException("Could not read $what. ${e.message}", e)
        } catch (e: IllegalArgumentException) {
            throw WifYarnException("Could not read $what. ${e.message}", e)
        }
    }

    /** Real files have a few brackets inside brackets. Thousands, from a damaged file, would crash the program. */
    private fun checkDepth(text: String, what: String) {
        var depth = 0
        var inString = false
        var i = 0
        while (i < text.length) {
            when (text[i]) {
                '"' -> inString = !inString
                '\\' -> if (inString) i++
                '{', '[' -> if (!inString && ++depth > MOST_DEPTH) throw WifYarnException("Could not read $what. It has too many brackets inside brackets")
                '}', ']' -> if (!inString) depth--
            }
            i++
        }
    }

    private const val MOST_DEPTH = 200

    /** An invisible character that some Windows programs put at the start of a text file. It is not part of the JSON. */
    private const val BYTE_ORDER_MARK = "\uFEFF"
}

/** A file could not be read. */
public class WifYarnException internal constructor(message: String, cause: Throwable? = null) : Exception(message, cause)
