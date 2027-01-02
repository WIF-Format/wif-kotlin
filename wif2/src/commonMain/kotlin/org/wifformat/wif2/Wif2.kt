package org.wifformat.wif2

import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Reads and writes WIF 2 drafts (`.wif2` files). They are UTF-8 JSON.
 *
 * WIF 2 is a proposal, and may still change.
 */
public object Wif2 {
    /**
     * The version that this library writes. It can read any version with the same number before the dot: a later
     * one, such as 2.1, has only added things that are safe to ignore.
     */
    public const val VERSION: String = "2.0"

    /** The number before the dot in [VERSION]. */
    private const val FIRST_NUMBER = 2

    /** The address of the schema for the files that this library writes. */
    internal const val DRAFT_SCHEMA: String = "https://developer.wif-format.org/v2/wif2.schema.json"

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
     * still have mistakes in it, such as a color order that names a missing yarn: see [diagnostics].
     *
     * @throws Wif2Exception if [text] is not a WIF 2 draft, or has a kind of entry this library does not
     *   know. Such an entry cannot be skipped, because the cloth would come out wrong.
     */
    @Throws(Wif2Exception::class)
    public fun readDraft(text: String): Draft = read(text, "wif", "a WIF 2 draft", Draft.serializer())

    /**
     * The text of a `.wif2` file. Its `$schema` and `wif` are always the ones for the version that this
     * library writes, whatever [draft] has. An unknown weave type is written as balanced, because its own word
     * was not kept.
     */
    public fun write(draft: Draft): String {
        val weaveType = if (draft.weaveType == WeaveType.UNKNOWN) WeaveType.BALANCED else draft.weaveType
        return json.encodeToString(Draft.serializer(), draft.copy(schema = DRAFT_SCHEMA, wif = VERSION, weaveType = weaveType))
    }

    private fun <T> read(text: String, versionField: String, what: String, serializer: DeserializationStrategy<T>): T {
        checkDepth(text, what)
        try {
            val root = json.parseToJsonElement(text.removePrefix(BYTE_ORDER_MARK)) as? JsonObject
            val version = root?.get(versionField) as? JsonPrimitive
                ?: throw Wif2Exception("This is not $what: it has no \"$versionField\" field")
            val number = if (version.isString) firstNumber(version.content) else null
            if (number == null || number < FIRST_NUMBER) {
                throw Wif2Exception("This is not $what this library can read: \"$versionField\" is $version, and should be text such as \"$VERSION\"")
            }
            if (number > FIRST_NUMBER) {
                throw Wif2Exception("This file needs a newer version of this program: \"$versionField\" is $version, and this program can read only version $FIRST_NUMBER")
            }
            return json.decodeFromJsonElement(serializer, root)
        } catch (e: SerializationException) {
            throw Wif2Exception("Could not read $what. ${e.message}", e)
        } catch (e: IllegalArgumentException) {
            throw Wif2Exception("Could not read $what. ${e.message}", e)
        }
    }

    /** The number before the dot: 2 for `2.1`. */
    private fun firstNumber(version: String): Int? = version.substringBefore('.').toIntOrNull()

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

    /** An invisible character that some Windows programs put at the start of a text file. It is not part of the JSON. */
    private const val BYTE_ORDER_MARK = "\uFEFF"
}

/** A file could not be read, or a draft has a mistake that keeps its ends or picks from being worked out. */
public class Wif2Exception internal constructor(message: String, cause: Throwable? = null) : Exception(message, cause)
