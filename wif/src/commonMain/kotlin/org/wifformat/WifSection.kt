package org.wifformat

/**
 * One keyline of a section, as written: `key=value`, or a line with no `=` (then [key] is `null`).
 *
 * [value] is trimmed but otherwise verbatim — an inline `;` comment is still attached, because WIF
 * only treats `;` as a comment after a number or boolean, never after a string. The typed accessors
 * on [WifSection] strip it when they parse a number or boolean.
 */
public data class WifLine(
    /** 1-based line number in the file, or 0 for a line built to be written. */
    val lineNumber: Int,
    val key: String?,
    val value: String,
)

/**
 * One `[SECTION]` of a WIF file with its keylines, before any WIF 1.1 interpretation.
 *
 * This is the type private-section extensions read from, and [build] makes one to write. Keyed access is case-insensitive. Keylines
 * whose key is a positive integer (`1=...`, `2=...`) are the section's *rows*; every other keyline is
 * a *key*. When a key or row appears twice, the last one wins.
 */
public class WifSection internal constructor(
    /** The name between the brackets, trimmed, as written. */
    public val name: String,
    /** Every body line in file order. */
    public val lines: List<WifLine>,
) {
    /** [name] upper-cased with runs of whitespace collapsed — the form all lookups use. */
    public val canonicalName: String = canonicalSectionName(name)

    /** True for `[PRIVATE <SourceID> <SectionName>]` sections. */
    public val isPrivate: Boolean =
        canonicalName == PRIVATE || canonicalName.startsWith("$PRIVATE ")

    /** The `<SourceID>` of a private section (upper-cased), or `null`. */
    public val sourceId: String? =
        if (isPrivate) canonicalName.removePrefix(PRIVATE).trim().substringBefore(' ').ifEmpty { null } else null

    /** The `<SectionName>` of a private section (upper-cased, may be empty), or `null`. */
    public val privateName: String? =
        if (isPrivate) canonicalName.removePrefix(PRIVATE).trim().substringAfter(' ', "") else null

    private val keyed: Map<String, WifLine>
    private val rowLines: Map<Int, WifLine>

    init {
        val k = LinkedHashMap<String, WifLine>()
        val r = LinkedHashMap<Int, WifLine>()
        for (line in lines) {
            val key = line.key ?: continue
            val index = key.toIntOrNull()
            if (index != null && index > 0) r[index] = line else k[key.lowercase()] = line
        }
        keyed = k
        rowLines = r
    }

    /** The non-row keys, in the case they were first written. */
    public val keys: List<String> get() = keyed.values.map { it.key!! }

    /** Lines that had no `=`. Not part of WIF 1.1, but some writers emit them. */
    public val bareLines: List<String> get() = lines.filter { it.key == null }.map { it.value }

    /** True when the section has no body lines at all. WIF treats an empty section as absent. */
    public val isEmpty: Boolean get() = lines.isEmpty()

    public fun has(key: String): Boolean = keyed.containsKey(key.lowercase())

    /** The [WifLine] for [key], for callers that want the line number. */
    public fun line(key: String): WifLine? = keyed[key.lowercase()]

    /** The value of [key] exactly as written (trimmed; any `;` kept), or `null` if absent. */
    public fun raw(key: String): String? = keyed[key.lowercase()]?.value

    /** The value of [key] as text, or `null` if absent or empty. A `;` here is literal text. */
    public fun string(key: String): String? = raw(key)?.ifEmpty { null }

    /** The value of [key] as an integer, or `null` if absent or not a number. */
    public fun int(key: String): Int? = raw(key)?.let(WifValues::int)

    /** The value of [key] as a real number, or `null` if absent or not a number. */
    public fun double(key: String): Double? = raw(key)?.let(WifValues::double)

    /** The value of [key] as a WIF boolean (`true/on/yes/1`, `false/off/no/0`), or `null`. */
    public fun boolean(key: String): Boolean? = raw(key)?.let(WifValues::boolean)

    /** The value of [key] as a comma-separated integer list, or `null` if absent. */
    public fun intList(key: String): List<Int>? = raw(key)?.let(WifValues::intList)

    /** The `N=value` rows, value as written. */
    public val rows: WifRows<String> get() = WifRows(rowLines.mapValues { it.value.value })

    /** The `N=value` rows with line numbers. */
    public val rowLineMap: Map<Int, WifLine> get() = rowLines

    /** Maps each row through [transform]; rows for which it returns `null` are dropped. */
    public fun <T : Any> rows(transform: (String) -> T?): WifRows<T> {
        val out = LinkedHashMap<Int, T>()
        for ((index, line) in rowLines) transform(line.value)?.let { out[index] = it }
        return WifRows(out)
    }

    public fun intRows(): WifRows<Int> = rows(WifValues::int)
    public fun doubleRows(): WifRows<Double> = rows(WifValues::double)
    public fun intListRows(): WifRows<List<Int>> = rows(WifValues::intList)
    public fun stringRows(): WifRows<String> = rows { it }

    override fun toString(): String = "WifSection[$name](${lines.size} lines)"

    public companion object {
        internal const val PRIVATE = "PRIVATE"

        /**
         * Builds a section to write, for example from a private-section extension:
         *
         * ```
         * WifSection.build("PRIVATE MYAPP YARNS") {
         *     put("Count", yarns.size)
         *     yarns.forEachIndexed { i, yarn -> row(i + 1, yarn.name) }
         * }
         * ```
         */
        public fun build(name: String, block: WifSectionBuilder.() -> Unit): WifSection =
            WifSectionBuilder(name).apply(block).build()
    }
}

internal fun canonicalSectionName(name: String): String =
    name.trim().split(WHITESPACE).filter { it.isNotEmpty() }.joinToString(" ").uppercase()

private val WHITESPACE = Regex("\\s+")
