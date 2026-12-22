package org.wifformat

/** One warp end with the `[WARP]` defaults applied. */
public data class WarpEnd(
    /** 1-based. */
    val number: Int,
    /** Shafts this end is threaded on; empty if unused. */
    val shafts: List<Int>,
    /** Color table index, or `null` if neither the row nor `[WARP]` gives one. */
    val color: Int?,
    val spacing: Double?,
    val thickness: Double?,
)

/** One weft pick with the `[WEFT]` defaults applied. */
public data class WeftPick(
    /** 1-based. */
    val number: Int,
    /** Treadles pressed for this pick; empty if none. */
    val treadles: List<Int>,
    /** Shafts lifted for this pick per `[LIFTPLAN]`; empty if none. */
    val liftShafts: List<Int>,
    val color: Int?,
    val spacing: Double?,
    val thickness: Double?,
)

/**
 * Every warp end, built the way WIF 1.1 prescribes: create `[WARP] Threads` ends with the `[WARP]`
 * defaults and no shafts, then overlay the rows the file has. Without a `Threads` count, the highest
 * row number in any warp section is used. Rows past `Threads` are ignored.
 */
public fun WifDocument.warpEnds(): List<WarpEnd> {
    val s = warp.settings
    val count = s?.threads?.takeIf { it > 0 }
        ?: maxOf(threading.maxNumber, warp.colors.maxNumber, warp.spacing.maxNumber, warp.thickness.maxNumber)
    return List(count) { i ->
        val n = i + 1
        WarpEnd(
            number = n,
            shafts = threading[n] ?: emptyList(),
            color = warp.colors[n] ?: s?.color,
            spacing = warp.spacing[n] ?: s?.spacing,
            thickness = warp.thickness[n] ?: s?.thickness,
        )
    }
}

/** Every weft pick; see [warpEnds] for the rules. */
public fun WifDocument.weftPicks(): List<WeftPick> {
    val s = weft.settings
    val count = s?.threads?.takeIf { it > 0 }
        ?: maxOf(treadling.maxNumber, liftplan.maxNumber, weft.colors.maxNumber, weft.spacing.maxNumber, weft.thickness.maxNumber)
    return List(count) { i ->
        val n = i + 1
        WeftPick(
            number = n,
            treadles = treadling[n] ?: emptyList(),
            liftShafts = liftplan[n] ?: emptyList(),
            color = weft.colors[n] ?: s?.color,
            spacing = weft.spacing[n] ?: s?.spacing,
            thickness = weft.thickness[n] ?: s?.thickness,
        )
    }
}
