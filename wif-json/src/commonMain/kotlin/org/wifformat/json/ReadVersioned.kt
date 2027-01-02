package org.wifformat.json

import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Ignores fields it does not know, as the guides ask, but not a `type` it does not know. */
@InternalWifApi
public val wifJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    prettyPrint = true
}

/**
 * Reads a file that is one JSON object with the version of its format in it, such as a draft or a yarn
 * collection. It can read any version with the same number before the dot as [version].
 *
 * @param versionField the name of the field that has the version, such as `wif`
 * @param version the version that the library writes, such as `2.0`
 * @param what what the file should be, for messages, such as "a WIF 2 draft"
 * @param error makes the exception to throw, from a message and a cause
 */
@InternalWifApi
public fun <T> Json.readVersioned(
    text: String,
    versionField: String,
    version: String,
    what: String,
    serializer: DeserializationStrategy<T>,
    error: (message: String, cause: Throwable?) -> Exception,
): T {
    if (hasTooManyBrackets(text)) throw error("Could not read $what. It has too many brackets inside brackets", null)
    try {
        val root = parseToJsonElement(text.removePrefix(BYTE_ORDER_MARK)) as? JsonObject
        val found = root?.get(versionField)
        if (found == null || found is JsonNull) {
            throw error("This is not $what: it has no \"$versionField\" field", null)
        }
        val foundNumber = (found as? JsonPrimitive)?.takeIf { it.isString }?.let { majorVersionNumber(it.content) }
            ?: throw error("The \"$versionField\" field of this file is not a version. It should be text, such as \"$version\"", null)
        val knownNumber = checkNotNull(majorVersionNumber(version))
        if (foundNumber < knownNumber) {
            throw error("This file is from an older version: \"$versionField\" is $found, and this program can read only version $knownNumber", null)
        }
        if (foundNumber > knownNumber) {
            throw error("This file needs a newer version of this program: \"$versionField\" is $found, and this program can read only version $knownNumber", null)
        }
        return decodeFromJsonElement(serializer, root)
    } catch (e: IllegalArgumentException) {
        // This is also what the JSON library throws: its SerializationException is one of these.
        throw error("Could not read $what. ${e.message}", e)
    }
}

/** The number before the dot: 2 for `2.1`. */
private fun majorVersionNumber(version: String): Int? = version.substringBefore('.').toIntOrNull()

/** Real files have a few brackets inside brackets. Thousands, from a damaged file, would crash the program. */
private fun hasTooManyBrackets(text: String): Boolean {
    var depth = 0
    var inString = false
    var i = 0
    while (i < text.length) {
        when (text[i]) {
            '"' -> inString = !inString
            '\\' -> if (inString) i++
            '{', '[' -> if (!inString && ++depth > MOST_DEPTH) return true
            '}', ']' -> if (!inString) depth--
        }
        i++
    }
    return false
}

private const val MOST_DEPTH = 200

/** An invisible character that some Windows programs put at the start of a text file. It is not part of the JSON. */
private const val BYTE_ORDER_MARK = "\uFEFF"
