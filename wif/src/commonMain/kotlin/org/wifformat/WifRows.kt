package org.wifformat

/**
 * The `N=value` rows of a WIF data section, keyed by their 1-based number.
 *
 * WIF data sections are *sparse*: a writer may leave out any row equal to the default, and rows may
 * appear in any order. So this is a map, not a list. Use [toList] to expand it once you know the
 * thread count and the default.
 */
public class WifRows<out T : Any> internal constructor(private val rows: Map<Int, T>) {

    /** The value of row [number] (1-based), or `null` if the file has no such row. */
    public operator fun get(number: Int): T? = rows[number]

    /** The row numbers present, ascending. */
    public val numbers: List<Int> get() = rows.keys.sorted()

    /** The highest row number present, or 0. */
    public val maxNumber: Int get() = rows.keys.maxOrNull() ?: 0

    /** How many rows are present (not the highest row number). */
    public val size: Int get() = rows.size

    public fun isEmpty(): Boolean = rows.isEmpty()

    public fun asMap(): Map<Int, T> = rows

    /** A dense list of [length] items, where index `i` holds row `i + 1` or [default] if absent. */
    public fun toList(length: Int = maxNumber, default: @UnsafeVariance T): List<T> =
        List(length) { rows[it + 1] ?: default }

    override fun equals(other: Any?): Boolean = other is WifRows<*> && other.rows == rows
    override fun hashCode(): Int = rows.hashCode()
    override fun toString(): String = "WifRows$rows"

    public companion object {
        private val EMPTY = WifRows<Nothing>(emptyMap())
        public fun <T : Any> empty(): WifRows<T> = EMPTY

        /** Rows from a map of row number (from 1) to value. */
        public fun <T : Any> of(rows: Map<Int, T>): WifRows<T> {
            require(rows.keys.all { it > 0 }) { "Row numbers start at 1" }
            return if (rows.isEmpty()) empty() else WifRows(LinkedHashMap(rows))
        }

        public fun <T : Any> of(vararg rows: Pair<Int, T>): WifRows<T> = of(rows.toMap())

        /**
         * Rows from a dense list, where index 0 is row 1. Items equal to [omit] are left out, which is
         * how WIF stores "same as the default": for example `fromList(colors, omit = warpDefaultColor)`.
         */
        public fun <T : Any> fromList(items: List<T>, omit: T? = null): WifRows<T> {
            val out = LinkedHashMap<Int, T>()
            items.forEachIndexed { i, item -> if (item != omit) out[i + 1] = item }
            return if (out.isEmpty()) empty() else WifRows(out)
        }

        /** One row per line of [text], for `[NOTES]`. Trailing blank lines are dropped. */
        public fun lines(text: String): WifRows<String> =
            fromList(text.replace("\r\n", "\n").replace('\r', '\n').trimEnd().split('\n').let { if (it == listOf("")) emptyList() else it })
    }
}
