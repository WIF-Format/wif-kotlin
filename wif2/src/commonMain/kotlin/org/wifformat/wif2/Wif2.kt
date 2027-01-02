package org.wifformat.wif2

import org.wifformat.json.readVersioned
import org.wifformat.json.wifJson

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

    /** The address of the schema for the files that this library writes. */
    internal const val DRAFT_SCHEMA: String = "https://developer.wif-format.org/v2/wif2.schema.json"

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
    public fun readDraft(text: String): Draft =
        wifJson.readVersioned(text, "wif", VERSION, "a WIF 2 draft", Draft.serializer(), ::Wif2Exception)

    /**
     * The text of a `.wif2` file. Its `$schema` and `wif` are always the ones for the version that this
     * library writes, whatever [draft] has. An unknown weave type is written as balanced, because its own word
     * was not kept.
     */
    public fun write(draft: Draft): String {
        val weaveType = if (draft.weaveType == WeaveType.UNKNOWN) WeaveType.BALANCED else draft.weaveType
        return wifJson.encodeToString(Draft.serializer(), draft.copy(schema = DRAFT_SCHEMA, wif = VERSION, weaveType = weaveType))
    }
}

/** A file could not be read. */
public class Wif2Exception internal constructor(message: String, cause: Throwable? = null) : Exception(message, cause)
