package org.wifformat

/**
 * Reads, and optionally writes, data that WIF 1.1 does not define — typically a program's
 * `[PRIVATE ...]` sections.
 *
 * Register extensions with a [WifReader]. After the standard sections are decoded, each extension
 * runs once, in registration order, and its result is stored on the document:
 *
 * ```
 * object MyYarns : WifPrivateSection<List<Yarn>>("MYAPP", "YARNS") {
 *     override fun decode(section: WifSection, document: WifDocument) =
 *         section.rows { Yarn.parse(it) }.toList(default = Yarn.NONE)
 *
 *     override fun encode(value: List<Yarn>, section: WifSectionBuilder, document: WifDocument) =
 *         value.forEachIndexed { i, yarn -> section.row(i + 1, yarn.format()) }
 * }
 *
 * val doc = WifReader(listOf(MyYarns)).read(bytes)
 * val yarns: List<Yarn>? = doc[MyYarns]
 * val text = WifWriter().write(doc.with(MyYarns, yarns + newYarn)).text
 * ```
 *
 * Implement this interface directly when the data spans several sections, or adds keylines to a
 * standard section. Use [WifPrivateSection] for the common one-section case.
 *
 * Identity matters: the same instance used to register must be used to look up, so declare
 * extensions as `object`s or keep a single instance.
 *
 * An exception thrown from [decode] or [encode] does not fail the read or write; it becomes an error
 * in the diagnostics. A failed decode leaves the value `null`; a failed encode keeps the program's
 * private sections (see [sourceIds]) as they were read.
 */
public interface WifExtension<T : Any> {
    /**
     * The `<SourceID>`s of the `[PRIVATE <SourceID> ...]` sections that belong to this extension's program,
     * in any case. [WifWriter] keeps every private section with one of these ids, even one that no extension
     * reads, and leaves out other programs'. [WifPrivateSection] fills this in.
     */
    public val sourceIds: Set<String> get() = emptySet()

    /**
     * Returns this extension's value, or `null` if the file has nothing for it. [document] has every
     * standard section decoded; its [WifDocument.file] gives raw access to every section.
     */
    public fun decode(document: WifDocument): T?

    /**
     * The sections to write for [value], or `null` if this extension only reads. Then the writer keeps
     * the program's private sections (see [sourceIds]) exactly as they were.
     *
     * Each returned section replaces any section of the same name in [WifDocument.file], so returning
     * an empty section removes one. A section with a standard name, such as `WEAVING`, adds its keylines
     * to that standard section; it cannot change a keyline the standard section already writes.
     */
    public fun encode(value: T, document: WifDocument): List<WifSection>? = null
}

/**
 * An extension that reads and writes one `[PRIVATE <sourceId> <sectionName>]` section. [decode] is
 * called only when that section is present and non-empty. Matching ignores case and extra whitespace.
 *
 * Override the three-argument [encode] to make it writable. Until then it only reads, and the writer
 * keeps the section exactly as it was read.
 */
public abstract class WifPrivateSection<T : Any>(
    public val sourceId: String,
    public val sectionName: String,
) : WifExtension<T> {

    override val sourceIds: Set<String> get() = setOf(sourceId)

    /** `PRIVATE <sourceId> <sectionName>`, as it appears between the brackets. */
    public val fullName: String
        get() = listOf(WifSection.PRIVATE, sourceId, sectionName).filter { it.isNotBlank() }.joinToString(" ")

    final override fun decode(document: WifDocument): T? {
        val section = document.file.section(fullName) ?: return null
        if (section.isEmpty) return null
        return decode(section, document)
    }

    public abstract fun decode(section: WifSection, document: WifDocument): T?

    /**
     * Writes [value] into [section], which is empty and already named [fullName]. Write nothing to
     * leave the section out of the file.
     *
     * The default does not write, which makes this extension read-only.
     */
    public open fun encode(value: T, section: WifSectionBuilder, document: WifDocument) {
        section.readOnly = true
    }

    final override fun encode(value: T, document: WifDocument): List<WifSection>? {
        val builder = WifSectionBuilder(fullName)
        encode(value, builder, document)
        return if (builder.readOnly) null else listOf(builder.build())
    }

    public companion object {
        /**
         * A [WifPrivateSection] from functions — convenient from Swift and for one-off extensions.
         * Without [encode] it only reads.
         */
        public fun <T : Any> of(
            sourceId: String,
            sectionName: String,
            encode: ((value: T, section: WifSectionBuilder, document: WifDocument) -> Unit)? = null,
            decode: (section: WifSection, document: WifDocument) -> T?,
        ): WifPrivateSection<T> = object : WifPrivateSection<T>(sourceId, sectionName) {
            override fun decode(section: WifSection, document: WifDocument): T? = decode(section, document)

            override fun encode(value: T, section: WifSectionBuilder, document: WifDocument) {
                if (encode == null) section.readOnly = true else encode(value, section, document)
            }
        }
    }
}
