package org.wifformat

/** Section names WIF 1.1 defines, shared by the reader and the writer. All canonical (upper case). */
internal object WifSections {
    const val WIF = "WIF"
    const val CONTENTS = "CONTENTS"
    const val TEXT = "TEXT"
    const val NOTES = "NOTES"
    const val WEAVING = "WEAVING"
    const val COLOR_PALETTE = "COLOR PALETTE"
    const val COLOR_TABLE = "COLOR TABLE"
    const val THREADING = "THREADING"
    const val TIEUP = "TIEUP"
    const val TREADLING = "TREADLING"
    const val LIFTPLAN = "LIFTPLAN"

    val SIDES = listOf("WARP", "WEFT")

    /** Per-thread sections of `[WARP]` and `[WEFT]`, without the side prefix. */
    val THREAD_SUFFIXES = listOf(
        "COLORS", "SPACING", "THICKNESS", "SPACING ZOOM", "THICKNESS ZOOM",
    )

    /** In the 1.1 text but not supported: read past with a note, never written. */
    val UNSUPPORTED: Set<String> = buildSet {
        for (side in SIDES) for (suffix in listOf("SYMBOLS", "SYMBOL PALETTE", "SYMBOL TABLE")) add("$side $suffix")
    }

    /** Every section the 1.1 format defines, including the ones it now asks writers to leave out. */
    val STANDARD: Set<String> = buildSet {
        addAll(listOf(WIF, CONTENTS, TEXT, NOTES, WEAVING, COLOR_PALETTE, COLOR_TABLE, THREADING, TIEUP, TREADLING, LIFTPLAN))
        for (side in SIDES) {
            add(side)
            for (suffix in THREAD_SUFFIXES) add("$side $suffix")
        }
        addAll(UNSUPPORTED)
    }

    /** Suspended or removed at 1.1. Read past, never written. */
    val OBSOLETE: Set<String> = setOf("TRANSLATIONS", "BITMAP FILE", "BITMAP IMAGE", "BITMAP IMAGE DATA", "DESIGN")
}
