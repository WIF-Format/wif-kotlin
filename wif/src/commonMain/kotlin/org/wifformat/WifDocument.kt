package org.wifformat

/**
 * A WIF 1.1 file: one that was read, or one built to be written.
 *
 * Every standard section is here in typed form, with values as the file states them — sparse rows are
 * not expanded and color indices are not resolved. Use [warpEnds], [weftPicks] and [rgb] for the
 * defaults-applied view the spec describes.
 *
 * A section that is missing or has no body is `null` (records) or empty (rows). `[CONTENTS]` is not
 * used to decide what is present; it is only exposed as [contents].
 *
 * Anything WIF 1.1 does not define — private sections, obsolete or unknown sections and keylines —
 * is still reachable through [file], and registered [WifExtension]s are read with [get].
 *
 * To write a file, build a document with the constructor (every argument is optional), or change one
 * that was read with [copy], attach private-section values with [with], and pass it to [WifWriter].
 * A document is immutable.
 */
public class WifDocument(
    public val header: WifHeader? = null,
    /** `[CONTENTS]` as written, keys upper-cased. Advisory only; files often get it wrong. Not written. */
    public val contents: Map<String, Boolean> = emptyMap(),
    public val text: WifText? = null,
    /** `[NOTES]`, one row per note line. [WifRows.lines] splits text into rows. */
    public val notes: WifRows<String> = WifRows.empty(),
    public val weaving: WifWeaving? = null,
    public val colorPalette: WifColorPalette? = null,
    /** `[COLOR TABLE]` in the palette's own range; see [rgb] for 0–255. */
    public val colorTable: WifRows<WifColor> = WifRows.empty(),
    public val warp: WifThreads = WifThreads(),
    public val weft: WifThreads = WifThreads(),
    /** `[THREADING]`: end -> shafts. Shaft 0 ("unused") is dropped, so an unused end is an empty list. */
    public val threading: WifRows<List<Int>> = WifRows.empty(),
    /** `[TIEUP]`: treadle -> shafts. Shaft 0 is dropped. */
    public val tieup: WifRows<List<Int>> = WifRows.empty(),
    /** `[TREADLING]`: pick -> treadles. Treadle 0 is dropped. */
    public val treadling: WifRows<List<Int>> = WifRows.empty(),
    /** `[LIFTPLAN]`: pick -> shafts. Shaft 0 is dropped. */
    public val liftplan: WifRows<List<Int>> = WifRows.empty(),
    /**
     * The file this document was read from, split into raw sections; empty for a built document. The
     * writer keeps the private sections in it that belong to the program's own [WifExtension]s.
     */
    public val file: WifFile = WifFile.EMPTY,
) {
    private val extensionValues = LinkedHashMap<WifExtension<*>, Any>()

    /** The [WifExtension.sourceIds], upper-cased, of every extension registered or added with [with]. */
    internal val ownSourceIds: MutableSet<String> = HashSet()
    internal val diagnosticLog: MutableList<WifDiagnostic> = ArrayList()

    /** Problems found while reading, in file order, then those not tied to a line, then extension errors. Empty for a clean file. */
    public val diagnostics: List<WifDiagnostic> get() = diagnosticLog

    /**
     * The value [extension] decoded, or `null` if it was not registered with the [WifReader] or found
     * nothing. While extensions are decoding, only extensions registered earlier are visible.
     */
    public operator fun <T : Any> get(extension: WifExtension<T>): T? {
        @Suppress("UNCHECKED_CAST")
        return extensionValues[extension] as T?
    }

    /** All extension values, in registration order. */
    public val extensions: Map<WifExtension<*>, Any> get() = extensionValues

    /**
     * A copy with [extension]'s value set to [value], or removed when [value] is `null`. The writer
     * writes it with [WifExtension.encode].
     */
    public fun <T : Any> with(extension: WifExtension<T>, value: T?): WifDocument {
        val copy = copy()
        copy.addSourceIds(extension)
        if (value == null) copy.extensionValues.remove(extension) else copy.extensionValues[extension] = value
        return copy
    }

    /** A copy with the given parts replaced. Extension values, [file] and [diagnostics] are kept. */
    public fun copy(
        header: WifHeader? = this.header,
        contents: Map<String, Boolean> = this.contents,
        text: WifText? = this.text,
        notes: WifRows<String> = this.notes,
        weaving: WifWeaving? = this.weaving,
        colorPalette: WifColorPalette? = this.colorPalette,
        colorTable: WifRows<WifColor> = this.colorTable,
        warp: WifThreads = this.warp,
        weft: WifThreads = this.weft,
        threading: WifRows<List<Int>> = this.threading,
        tieup: WifRows<List<Int>> = this.tieup,
        treadling: WifRows<List<Int>> = this.treadling,
        liftplan: WifRows<List<Int>> = this.liftplan,
        file: WifFile = this.file,
    ): WifDocument {
        val copy = WifDocument(
            header, contents, text, notes, weaving, colorPalette, colorTable,
            warp, weft, threading, tieup, treadling, liftplan, file,
        )
        copy.extensionValues.putAll(extensionValues)
        copy.ownSourceIds.addAll(ownSourceIds)
        copy.diagnosticLog.addAll(diagnosticLog)
        return copy
    }

    /** Private sections that no registered [WifPrivateSection] extension claimed. */
    public val unclaimedPrivateSections: List<WifSection>
        get() {
            val claimed = extensionValues.keys.filterIsInstance<WifPrivateSection<*>>()
                .map { canonicalSectionName(it.fullName) }.toSet()
            return file.privateSections.filter { it.canonicalName !in claimed }
        }

    /**
     * Color table entry [index] rescaled to 0–255 using the palette `Range` (0–255 if absent), or
     * `null` if the table has no such entry.
     */
    public fun rgb(index: Int): WifColor? =
        colorTable[index]?.to8Bit(colorPalette?.range ?: WifColorRange.EIGHT_BIT)

    private fun addSourceIds(extension: WifExtension<*>) {
        extension.sourceIds.mapTo(ownSourceIds) { it.trim().uppercase() }
    }

    internal fun runExtensions(extensions: List<WifExtension<*>>) {
        for (extension in extensions) {
            addSourceIds(extension)
            try {
                extension.decode(this)?.let { extensionValues[extension] = it }
            } catch (e: Exception) {
                diagnosticLog += WifDiagnostic(
                    WifDiagnostic.Severity.ERROR,
                    "Extension ${extension::class.simpleName ?: "?"} failed: ${e.message ?: e::class.simpleName}",
                    (extension as? WifPrivateSection<*>)?.let { canonicalSectionName(it.fullName) },
                )
            }
        }
    }

    override fun toString(): String =
        "WifDocument(title=${text?.title}, shafts=${weaving?.shafts}, treadles=${weaving?.treadles}, " +
            "warp=${warp.settings?.threads}, weft=${weft.settings?.threads})"
}
