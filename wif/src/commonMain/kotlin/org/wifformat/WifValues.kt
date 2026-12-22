package org.wifformat

import kotlin.math.abs

/**
 * The WIF value grammar, exposed so private-section extensions read and write values the same way the
 * standard sections do. The parsing functions are total: bad input gives `null`, never an exception.
 */
public object WifValues {

    private val TRUE = setOf("true", "on", "yes", "1")
    private val FALSE = setOf("false", "off", "no", "0")

    /** Removes an inline `; comment`. Only valid for numeric and boolean values — never for text. */
    public fun stripComment(value: String): String = value.substringBefore(';').trim()

    /**
     * An integer, after stripping an inline comment. Accepts a leading numeric prefix (`"12 ends"`
     * -> 12) since some writers append units without a `;`. A real (`"4.0"`) is truncated.
     */
    public fun int(value: String): Int? {
        val t = stripComment(value)
        t.toIntOrNull()?.let { return it }
        return double(t)?.let { d ->
            when {
                d.isNaN() -> null
                d >= Int.MAX_VALUE -> Int.MAX_VALUE
                d <= Int.MIN_VALUE -> Int.MIN_VALUE
                else -> d.toInt()
            }
        }
    }

    /**
     * A real number, after stripping an inline comment. Accepts a leading numeric prefix. A value that
     * is only digits, one comma and digits (`0,05`) is read with the comma as the decimal point: WIF
     * requires a period, but some programs write their locale's decimal comma.
     */
    public fun double(value: String): Double? {
        var t = stripComment(value)
        if (t.isEmpty()) return null
        if (isDecimalComma(t)) t = t.replace(',', '.')
        var i = 0
        if (t[0] == '+' || t[0] == '-') i++
        var sawDigit = false
        while (i < t.length && t[i].isDigit()) { i++; sawDigit = true }
        if (i < t.length && t[i] == '.') {
            i++
            while (i < t.length && t[i].isDigit()) { i++; sawDigit = true }
        }
        if (!sawDigit) return null
        if (i < t.length && (t[i] == 'e' || t[i] == 'E')) {
            var j = i + 1
            if (j < t.length && (t[j] == '+' || t[j] == '-')) j++
            if (j < t.length && t[j].isDigit()) {
                while (j < t.length && t[j].isDigit()) j++
                i = j
            }
        }
        return t.substring(0, i).toDoubleOrNull()
    }

    /** True for a real number written with a decimal comma, such as `0,05`. */
    public fun isDecimalComma(value: String): Boolean = DECIMAL_COMMA.matches(stripComment(value))

    private val DECIMAL_COMMA = Regex("[+-]?\\d+,\\d+")

    /** A WIF boolean: `true/on/yes/1` or `false/off/no/0`, case-insensitive. Anything else is `null`. */
    public fun boolean(value: String): Boolean? {
        val t = stripComment(value).lowercase()
        return when (t) {
            in TRUE -> true
            in FALSE -> false
            else -> null
        }
    }

    /**
     * A comma-separated integer list. Empty items are skipped; an item that is not a number makes the
     * whole value `null`. An empty value is an empty list (WIF treats it the same as an omitted one).
     */
    public fun intList(value: String): List<Int>? {
        val t = stripComment(value)
        if (t.isEmpty()) return emptyList()
        val out = ArrayList<Int>()
        for (item in t.split(',')) {
            val s = item.trim()
            if (s.isEmpty()) continue
            out += int(s) ?: return null
        }
        return out
    }

    /** Splits a comma-separated value into trimmed fields, keeping empty ones. Does not strip comments. */
    public fun fields(value: String): List<String> = value.split(',').map { it.trim() }

    /** Writes a WIF boolean as `1` or `0`. */
    public fun format(value: Boolean): String = if (value) "1" else "0"

    /** Writes a comma-separated integer list, for example `1,3,5`. */
    public fun format(values: List<Int>): String = values.joinToString(",")

    /**
     * Writes a real number with a period as the decimal point and no exponent, in the shortest form
     * that reads back as exactly the same number: `0.04`, `24`, `0.041666666666666664`.
     *
     * @throws IllegalArgumentException if [value] is NaN or infinite.
     */
    public fun format(value: Double): String {
        require(value.isFinite()) { "WIF cannot store $value" }
        if (value == 0.0) return "0"
        // Every platform's toString gives a form that reads back exactly, but some use an exponent
        // ("1.0E-7", "1e-7"). Moving the decimal point in the text keeps every digit.
        val text = abs(value).toString()
        val e = text.indexOfFirst { it == 'e' || it == 'E' }
        val mantissa = if (e < 0) text else text.substring(0, e)
        val exponent = if (e < 0) 0 else text.substring(e + 1).removePrefix("+").toInt()
        val dot = mantissa.indexOf('.')
        val digits = mantissa.replace(".", "")
        val point = (if (dot < 0) mantissa.length else dot) + exponent
        val plain = when {
            point <= 0 -> "0." + "0".repeat(-point) + digits
            point >= digits.length -> digits + "0".repeat(point - digits.length)
            else -> digits.substring(0, point) + "." + digits.substring(point)
        }
        val whole = plain.substringBefore('.').trimStart('0').ifEmpty { "0" }
        val fraction = plain.substringAfter('.', "").trimEnd('0')
        val sign = if (value < 0) "-" else ""
        return if (fraction.isEmpty()) sign + whole else "$sign$whole.$fraction"
    }
}
