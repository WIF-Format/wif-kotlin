package org.wifformat

/**
 * Writes WIF 1.1 files.
 *
 * ```
 * val doc = WifDocument(
 *     header = WifHeader(sourceProgram = "My Loom App", sourceVersion = "2.0", date = "March 3, 2026"),
 *     weaving = WifWeaving(shafts = 4, treadles = 4, risingShed = true),
 *     ...
 * )
 * val result = WifWriter().write(doc)
 * file.writeBytes(result.bytes)        // UTF-8
 * result.diagnostics.forEach(::println) // anything changed or left out
 * ```
 *
 * The writer follows the guide's rules for writers, so a program does not have to:
 *
 * - `Version=1.1` and `[CONTENTS]` are always written, from the sections actually present.
 * - `Rising Shed` is always written, as `1` when the document leaves it `null`.
 * - `[LIFTPLAN]` is written for every draft. If the document has a tie-up and treadling but no lift
 *   plan, one is worked out from them (see [deriveLiftplan]).
 * - The parts the guide says not to write are left out: e-mail addresses, the zoom sections and
 *   keylines, and `Units=Decipoints` (written as `Inches`). The obsolete `[TRANSLATIONS]`, `[BITMAP ...]`
 *   and `[DESIGN]` sections are not copied from a file that was read.
 * - Text is UTF-8. Rows are in ascending order. Real numbers use a period and no exponent.
 * - [WifExtension] values on the document are written with their encoder. Of the other private sections
 *   in a file that was read, the program's own are kept, and other programs' are left out (see
 *   [keepUnknownSections]).
 *
 * Writing never throws on document content: anything left out, changed or missing is reported in
 * [WifWriteResult.diagnostics]. A writer is immutable and safe to share between threads.
 */
public class WifWriter(
    /** `"\r\n"` (the default, which every program reads) or `"\n"`. */
    public val lineEnding: String = "\r\n",
    /**
     * Also copy other programs' private sections, and sections that are not part of WIF 1.1, from
     * [WifDocument.file]. Off by default: the guide does not ask a program to keep them, and if the
     * draft was changed they might not match it any more.
     *
     * A program's own private sections are always kept. They are the ones with the
     * [source id][WifExtension.sourceIds] of an extension that was registered with the [WifReader].
     */
    public val keepUnknownSections: Boolean = false,
    /**
     * When the document has a tie-up and treadling but no lift plan, write a `[LIFTPLAN]` with, for each
     * pick, the shafts tied to its treadles. The guide asks writers to include a lift plan for every
     * draft, because some programs read only that.
     */
    public val deriveLiftplan: Boolean = true,
) {
    init {
        require(lineEnding == "\r\n" || lineEnding == "\n") { "lineEnding must be \"\\r\\n\" or \"\\n\"" }
    }

    /** Writes [document] as WIF 1.1 text. */
    public fun write(document: WifDocument): WifWriteResult = WifStandardEncoder(this, document).encode()
}

/** The output of [WifWriter.write]. */
public class WifWriteResult internal constructor(
    /** The file's text. */
    public val text: String,
    /** What the writer changed, left out, or found missing. Empty when the document wrote as-is. */
    public val diagnostics: List<WifDiagnostic>,
) {
    /** The file's bytes, UTF-8 without a byte order mark. */
    public val bytes: ByteArray get() = text.encodeToByteArray()

    override fun toString(): String = text
}
