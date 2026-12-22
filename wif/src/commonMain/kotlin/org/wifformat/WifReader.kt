package org.wifformat

/**
 * Reads WIF 1.1 files.
 *
 * ```
 * val doc = WifReader().read(bytes)               // standard sections only
 * val doc = WifReader(listOf(MyYarns)).read(bytes) // plus your private sections
 * ```
 *
 * Reading never throws on file content: malformed values are skipped and reported in
 * [WifDocument.diagnostics]. A reader is immutable and safe to share between threads, provided its
 * extensions are.
 */
public class WifReader(
    /** Run after the standard sections, in this order. See [WifExtension]. */
    public val extensions: List<WifExtension<*>> = emptyList(),
) {
    /** Reads file bytes. Tries UTF-8 and falls back to ISO-8859-1 (Latin-1); a UTF-8 BOM is skipped. */
    public fun read(bytes: ByteArray): WifDocument = read(WifCharset.decode(bytes))

    /** Reads file text that has already been decoded from bytes. */
    public fun read(text: String): WifDocument {
        val diagnostics = Diagnostics()
        val file = WifParser.parse(text, diagnostics)
        val document = WifStandardDecoder(file, diagnostics).decode()
        document.runExtensions(extensions)
        return document
    }

    /** A copy of this reader with [extension] added after the existing ones. */
    public fun with(extension: WifExtension<*>): WifReader = WifReader(extensions + extension)
}

/**
 * Bytes-to-text for WIF files: strict UTF-8, else ISO-8859-1. The 1997 text says ASCII; real files are
 * a mix of UTF-8 and Latin-1, and Latin-1 maps every byte, so this never fails.
 */
internal object WifCharset {

    private val UTF8_BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())

    fun decode(bytes: ByteArray): String {
        val hasBom = bytes.size >= 3 && (0..2).all { bytes[it] == UTF8_BOM[it] }
        val body = if (hasBom) bytes.copyOfRange(3, bytes.size) else bytes
        return try {
            body.decodeToString(throwOnInvalidSequence = true)
        } catch (_: CharacterCodingException) {
            buildString(body.size) { for (b in body) append((b.toInt() and 0xFF).toChar()) }
        }
    }
}
