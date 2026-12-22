package org.wifformat

/**
 * `[WIF]` — about the file itself. The writer always writes `Version=1.1`; [sourceProgram] and [date]
 * are required by the format.
 */
public data class WifHeader(
    /** As written, e.g. `"1.1"`. Ignored when writing. */
    val version: String? = null,
    /** Free text with no reliable format (`"April 20, 1997"`, `"10/22/2016"`, ...). */
    val date: String? = null,
    val sourceProgram: String? = null,
    val sourceVersion: String? = null,
    /**
     * The company or developer that makes the program, to tell apart programs with similar names.
     * Optional. The 1997 text made this a contact e-mail address; a shared file should not carry one,
     * so a value containing `@` is never read or written.
     */
    val developers: String? = null,
)

/** `[TEXT]` — title and artist. Contact keylines (address, e-mail, phone, fax) are not modelled. */
public data class WifText(
    val title: String? = null,
    val author: String? = null,
)

/** `[WEAVING]` — the loom. */
public data class WifWeaving(
    val shafts: Int? = null,
    val treadles: Int? = null,
    /**
     * `null` when the keyline is absent. The 1997 text says an absent boolean is false; most current
     * software assumes a rising shed instead. Choose the default that fits your program. The writer
     * always writes the keyline, as `1` when this is `null`.
     */
    val risingShed: Boolean? = null,
)

/** The `Range=min,max` of `[COLOR PALETTE]`: the scale each R, G and B channel is written in. */
public data class WifColorRange(val min: Int, val max: Int) {
    public companion object {
        public val EIGHT_BIT: WifColorRange = WifColorRange(0, 255)
    }
}

/** `[COLOR PALETTE]`. */
public data class WifColorPalette(
    /** Number of entries in `[COLOR TABLE]`. The writer uses the table's size instead. */
    val entries: Int? = null,
    /** The writer uses `0,255` when this is `null`. */
    val range: WifColorRange? = null,
)

/** An R, G, B triple in whatever [WifColorRange] the file uses. */
public data class WifColor(val r: Int, val g: Int, val b: Int) {

    /** This color rescaled from [range] to 0–255, clamped. */
    public fun to8Bit(range: WifColorRange): WifColor {
        if (range == WifColorRange.EIGHT_BIT) return this
        val span = range.max - range.min
        if (span <= 0) return this
        fun scale(v: Int): Int = (((v - range.min).toLong() * 255 + span / 2) / span).toInt().coerceIn(0, 255)
        return WifColor(scale(r), scale(g), scale(b))
    }
}

/**
 * The `Units=` of `[WARP]` / `[WEFT]`. [DECIPOINTS] is only ever read: programs disagree about what
 * it means, so the writer writes `Inches` in its place, as the guide asks.
 */
public enum class WifUnits {
    DECIPOINTS, INCHES, CENTIMETERS;

    internal companion object {
        fun parse(value: String): WifUnits? = when (value.trim().lowercase()) {
            "decipoints" -> DECIPOINTS
            "inches" -> INCHES
            "centimeters", "centimetres" -> CENTIMETERS
            else -> null
        }
    }
}

/**
 * `[WARP]` or `[WEFT]` — the thread count and the defaults every end or pick starts with.
 *
 * The obsolete `Colors=`, `Palette=` and `ColorMix=` keylines are ignored, and so are `Symbol=` and
 * `Symbol Number=`: symbols are not supported (see [WifThreads]).
 */
public data class WifThreadSettings(
    /** Number of ends (warp) or picks (weft). The writer counts the rows when this is `null`. */
    val threads: Int? = null,
    /** Default index into the color table. */
    val color: Int? = null,
    /** The optional `R,G,B` after the index in older `Color=index,R,G,B` files. Never written. */
    val colorRgb: WifColor? = null,
    val units: WifUnits? = null,
    val spacing: Double? = null,
    val thickness: Double? = null,
    /** Never implemented by any program, so never written. */
    val spacingZoom: Int? = null,
    /** Never implemented by any program, so never written. */
    val thicknessZoom: Int? = null,
)

/**
 * Everything WIF 1.1 says about one side of the cloth: the `[WARP]` / `[WEFT]` settings and the
 * per-thread data sections. Rows are sparse; a missing row means "use [settings]' default".
 *
 * Symbols (`[WARP SYMBOL PALETTE]`, `[WARP SYMBOL TABLE]`, `[WARP SYMBOLS]` and the same for the
 * weft) are not supported. They are in the 1.1 text, but weaving programs do not use them, so the
 * reader ignores them with a note and the writer never writes them.
 */
public data class WifThreads(
    val settings: WifThreadSettings? = null,
    /** `[WARP COLORS]` / `[WEFT COLORS]`: color table index. A trailing obsolete `,R,G,B` is ignored. */
    val colors: WifRows<Int> = WifRows.empty(),
    val spacing: WifRows<Double> = WifRows.empty(),
    val thickness: WifRows<Double> = WifRows.empty(),
    /** Never implemented by any program, so never written. */
    val spacingZoom: WifRows<Int> = WifRows.empty(),
    /** Never implemented by any program, so never written. */
    val thicknessZoom: WifRows<Int> = WifRows.empty(),
)
