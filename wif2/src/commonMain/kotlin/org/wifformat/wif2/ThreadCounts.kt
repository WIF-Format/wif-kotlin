package org.wifformat.wif2

import kotlin.math.floor

/*
 * Counts the ends and picks of a draft, to check that there are some, that there are not too many, and that the
 * lists come out even. A draft is stored the way it is printed, with brackets: "repeat these four ends 10 times".
 * That counts as 40 ends.
 *
 * There is one function for each kind of list in a draft. They all work the same way, so to understand them,
 * read the first one. They expect a list that DraftCheck found no errors in.
 */

/** The most times a repeat can repeat, and the most threads in a row that one color entry can give. */
internal const val MOST_TIMES: Int = 10_000

/** How many repeats can be inside each other, counting the outer one. */
internal const val MOST_REPEAT_LEVELS: Int = 2

/** The most ends in a warp, or picks in a piece. It keeps a damaged file from using up the memory. */
internal const val MOST_THREADS: Int = 100_000

/** How many ends the threading has. An end is one thread of the warp. */
internal fun Draft.countEnds(entries: List<ThreadingEntry>): Long = entries.sumOf { entry ->
    when (entry) {
        is ThreadingEntry.Ends -> entry.shafts.size.toLong()
        is ThreadingEntry.MultiShaftEnd -> 1L
        is ThreadingEntry.HeddleEnds -> entry.through.size.toLong()
        // A floating selvedge is a thread, but it does not go through a heddle. It is not part of the pattern.
        is ThreadingEntry.FloatingSelvedge -> 0L
        // A marker is a note to the weaver, and not a thread.
        is ThreadingEntry.Marker -> 0L
        is ThreadingEntry.Block -> countEnds(blocks?.threading.orEmpty().getValue(entry.name))
        is ThreadingEntry.Repeat -> entry.times * countEnds(entry.of)
    }
}

/** How many picks are in the list. A pick is one pass of the weft. */
internal fun Draft.countPicks(entries: List<PickEntry>): Long = entries.sumOf { entry ->
    when (entry) {
        is PickEntry.Treadles -> entry.picks.size.toLong()
        is PickEntry.Lift -> entry.picks.size.toLong()
        is PickEntry.Heddles -> entry.picks.size.toLong()
        // A marker is a note to the weaver, and not a pick.
        is PickEntry.Marker -> 0L
        is PickEntry.Block -> countPicks(blocks?.weaving.orEmpty().getValue(entry.name))
        is PickEntry.Repeat -> entry.times * countPicks(entry.of)
    }
}

/** How many ends or picks a color order gives the colors of. */
internal fun countColors(entries: List<ColorEntry>): Long = entries.sumOf { entry ->
    when (entry) {
        is ColorEntry.Threads -> entry.count.toLong()
        is ColorEntry.Repeat -> entry.times * countColors(entry.of)
    }
}

/** How many slot ends the pattern of a pick-up stick is for. */
internal fun countSlots(entries: List<PickupEntry>): Long = entries.sumOf { entry ->
    when (entry) {
        is PickupEntry.Slots -> entry.stick.size.toLong()
        is PickupEntry.Repeat -> entry.times * countSlots(entry.of)
    }
}

/**
 * How many picks [section] has when it is woven, without its tabby picks.
 *
 * @param sheds how many picks are in its list of picks
 * @param colors how many are in its color order
 */
internal fun Draft.patternPickCount(piece: Piece, section: Section, sheds: Long, colors: Long): Long {
    val length = section.length ?: return maxOf(sheds, colors)
    // The sett is how many picks there are in an inch (or a centimeter).
    val sett = section.sett ?: piece.sett ?: weft.sett ?: return sheds

    // Weave the whole list as many times as comes closest to the length. Tabby doubles the picks.
    val picksInOneRepeat = if (section.tabby == null) sheds else sheds * 2
    val repeats = length * sett / picksInOneRepeat
    // A half rounds up. The tiny addition is for a length such as 0.35, which is not stored exactly.
    val rounded = floor(repeats + 0.5 + 0.000000001)
    return rounded.coerceIn(1.0, MOST_THREADS + 1.0).toLong() * sheds
}
