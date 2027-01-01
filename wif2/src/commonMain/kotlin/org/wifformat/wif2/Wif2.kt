package org.wifformat.wif2

import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Reads and writes WIF 2 files: drafts (`.wif2`) and yarn collections (`.wifyarn`). Both are UTF-8 JSON.
 *
 * WIF 2 is a proposal, and may still change.
 */
public object Wif2 {
    public const val VERSION: Int = 2

    public const val DRAFT_SCHEMA: String = "https://wif-format.org/schema/wif2.schema.json"
    public const val YARNS_SCHEMA: String = "https://wif-format.org/schema/wif2-yarns.schema.json"

    /** Ignores fields it does not know, as the guide asks, but not a `type` it does not know. */
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        prettyPrint = true
    }

    /**
     * Reads a draft. A field this library does not know is ignored.
     *
     * This checks that each field has the right kind of value, and nothing more. A draft can be read and
     * still have mistakes in it, such as a color order that names a missing yarn.
     *
     * @throws Wif2Exception if [text] is not a WIF 2 draft, or has a kind of entry this library does not
     *   know. Such an entry cannot be skipped, because the cloth would come out wrong.
     */
    @Throws(Wif2Exception::class)
    public fun readDraft(text: String): Draft = read(text, "wif", "a WIF 2 draft", Draft.serializer())

    /** Reads a yarn collection. @throws Wif2Exception if [text] is not one. */
    @Throws(Wif2Exception::class)
    public fun readYarnCollection(text: String): YarnCollection =
        read(text, "wifYarns", "a WIF 2 yarn collection", YarnCollection.serializer())

    /** The text of a `.wif2` file. */
    public fun write(draft: Draft): String =
        json.encodeToString(Draft.serializer(), draft.copy(schema = draft.schema ?: DRAFT_SCHEMA))

    /** The text of a `.wifyarn` file. */
    public fun write(collection: YarnCollection): String =
        json.encodeToString(YarnCollection.serializer(), collection.copy(schema = collection.schema ?: YARNS_SCHEMA))

    private fun <T> read(text: String, versionField: String, what: String, serializer: DeserializationStrategy<T>): T {
        checkDepth(text, what)
        try {
            val root = json.parseToJsonElement(text.removePrefix("\uFEFF")) as? JsonObject
            val version = root?.get(versionField) as? JsonPrimitive
                ?: throw Wif2Exception("This is not $what: it has no \"$versionField\" field")
            if (version.intOrNull != VERSION) {
                throw Wif2Exception("This is not $what this library can read: \"$versionField\" is ${version.contentOrNull}, not $VERSION")
            }
            return json.decodeFromJsonElement(serializer, root)
        } catch (e: SerializationException) {
            throw Wif2Exception("Could not read $what. ${e.message}", e)
        } catch (e: IllegalArgumentException) {
            throw Wif2Exception("Could not read $what. ${e.message}", e)
        }
    }

    /** Real drafts have a few brackets inside brackets. Thousands, from a damaged file, would crash the program. */
    private fun checkDepth(text: String, what: String) {
        var depth = 0
        var inString = false
        var i = 0
        while (i < text.length) {
            when (text[i]) {
                '"' -> inString = !inString
                '\\' -> if (inString) i++
                '{', '[' -> if (!inString && ++depth > MOST_DEPTH) throw Wif2Exception("Could not read $what. It has too many brackets inside brackets")
                '}', ']' -> if (!inString) depth--
            }
            i++
        }
    }

    private const val MOST_DEPTH = 200
}

/** A file could not be read. */
public class Wif2Exception internal constructor(message: String, cause: Throwable? = null) : Exception(message, cause)
