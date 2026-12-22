package org.wifformat

/**
 * Collects the keylines of one section to write. Get one from [WifSection.build], or as the
 * `section` argument of [WifPrivateSection.encode].
 *
 * Writing a key or row a second time replaces the first value, so a built section never has
 * duplicates. A `null` value writes nothing, so optional fields can be passed straight through.
 *
 * Values are written as given, except that line breaks and other control characters (tab excepted)
 * become spaces, because a value has to stay on one line. Keys are checked instead: a key that could
 * not be read back is a programming error and throws [IllegalArgumentException].
 */
public class WifSectionBuilder internal constructor(name: String) {

    /** The name between the brackets. */
    public val name: String = name.trim()

    private val lines = LinkedHashMap<String, WifLine>()

    /** Set by [WifPrivateSection]'s default `encode`, which marks an extension as read-only. */
    internal var readOnly: Boolean = false

    init {
        require(this.name.isNotEmpty()) { "A section name cannot be empty" }
        require(this.name.none { it == ']' || it == '[' || it < ' ' }) { "Section name '$name' cannot be written" }
    }

    /** Writes `key=value`. */
    public fun put(key: String, value: String?) {
        if (value == null) return
        val k = checkKey(key)
        lines[normalized(k)] = WifLine(0, k, clean(value))
    }

    public fun put(key: String, value: Int?): Unit = put(key, value?.toString())

    /** Writes a real number with [WifValues.format]. */
    public fun put(key: String, value: Double?): Unit = put(key, value?.let(WifValues::format))

    /** Writes `1` or `0`. */
    public fun put(key: String, value: Boolean?): Unit = put(key, value?.let(WifValues::format))

    /** Writes a comma-separated list. An empty list writes nothing: WIF treats it as omitted. */
    public fun put(key: String, value: List<Int>?): Unit =
        put(key, value?.takeIf { it.isNotEmpty() }?.let(WifValues::format))

    /** Writes row [number] (from 1) as `number=value`. */
    public fun row(number: Int, value: String) {
        require(number > 0) { "Row numbers start at 1, not $number" }
        lines[number.toString()] = WifLine(0, number.toString(), clean(value))
    }

    public fun row(number: Int, value: Int): Unit = row(number, value.toString())

    public fun row(number: Int, value: Double): Unit = row(number, WifValues.format(value))

    /** Writes a list row. An empty list writes `0`, WIF's "none" for shafts and treadles. */
    public fun row(number: Int, value: List<Int>): Unit = row(number, value.ifEmpty { listOf(0) }.let(WifValues::format))

    /** Writes every row of [rows] in ascending order, each through [format]. */
    public fun <T : Any> rows(rows: WifRows<T>, format: (T) -> String) {
        for (number in rows.numbers) row(number, format(rows[number]!!))
    }

    /** True if [key] (any case) or the row with that number has been written. */
    public fun has(key: String): Boolean = lines.containsKey(normalized(key))

    /** True when nothing has been written. An empty section is left out of the file. */
    public val isEmpty: Boolean get() = lines.isEmpty()

    /** Copies a line that was read from a file. Returns false if the key is already written. */
    internal fun copy(line: WifLine): Boolean {
        val key = line.key
        if (key == null) {
            lines["\u0000${lines.size}"] = WifLine(0, null, line.value)
            return true
        }
        val normalized = normalized(key)
        if (lines.containsKey(normalized)) return false
        lines[normalized] = WifLine(0, key, line.value)
        return true
    }

    internal fun build(): WifSection = WifSection(name, lines.values.toList())

    private fun normalized(key: String): String {
        val k = key.trim().lowercase()
        return k.toIntOrNull()?.takeIf { it > 0 }?.toString() ?: k
    }

    private fun checkKey(key: String): String {
        val k = key.trim()
        require(k.isNotEmpty()) { "A key cannot be empty" }
        require(k[0] != '[' && k[0] != ';') { "Key '$k' would not read back: a key cannot start with '[' or ';'" }
        require(k.none { it == '=' || it < ' ' }) { "Key '$k' cannot contain '=' or control characters" }
        return k
    }

    internal companion object {
        /** Line breaks and other control characters (tab excepted) become spaces. */
        fun clean(value: String): String =
            if (value.none { it < ' ' && it != '\t' }) value
            else buildString(value.length) { for (c in value) append(if (c < ' ' && c != '\t') ' ' else c) }

        fun needsCleaning(value: String): Boolean = value.any { it < ' ' && it != '\t' }
    }
}
