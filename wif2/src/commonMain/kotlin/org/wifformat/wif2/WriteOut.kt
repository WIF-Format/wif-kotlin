package org.wifformat.wif2

/*
 * A draft is stored the way it is printed, with brackets: "repeat these four ends 10 times". A loom needs
 * every end and every pick. The functions here write the brackets out.
 *
 * There is one function for each kind of list in a draft: the threading, the picks, a color order, and the
 * pattern of a pick-up stick. They all work the same way, so to understand them, read the first one.
 *
 * They expect a list that DraftCheck found no errors in.
 */

/** The most times a repeat can repeat, and the most threads in a row that one color entry can give. */
internal const val MOST_TIMES: Int = 10_000

/** How many repeats can be inside each other, counting the outer one. */
internal const val MOST_REPEAT_LEVELS: Int = 2

/** The most ends in a warp, or picks in a piece. It keeps a damaged file from using up the memory. */
internal const val MOST_THREADS: Int = 100_000

/** Where one end goes: on these shafts, or through these places in the heddles of a rigid-heddle loom. */
internal data class EndPlace(val shafts: List<Int> = emptyList(), val through: List<HeddlePlace> = emptyList())

/** The yarns that one end or pick is made of, and its sett if it has its own. */
internal data class ThreadColor(val yarns: List<String>, val sett: Double?)

/**
 * The threading: where each end goes, in order. An end is one thread of the warp.
 *
 * For example, "1, 2, and then twice: 3, 4" gives the shafts 1, 2, 3, 4, 3, 4.
 */
internal fun Draft.writeOutThreading(entries: List<ThreadingEntry>): List<EndPlace> {
    val ends = ArrayList<EndPlace>()
    for (entry in entries) {
        when (entry) {
            is ThreadingEntry.Ends -> {
                for (shaft in entry.shafts) ends.add(EndPlace(shafts = listOf(shaft)))
            }
            is ThreadingEntry.MultiShaftEnd -> ends.add(EndPlace(shafts = entry.shafts))
            is ThreadingEntry.HeddleEnds -> {
                for (places in entry.through) ends.add(EndPlace(through = places))
            }
            // A floating selvedge is a thread, but it does not go through a heddle. It is not part of the pattern.
            is ThreadingEntry.FloatingSelvedge -> {}
            // A marker is a note to the weaver, and not a thread.
            is ThreadingEntry.Marker -> {}
            is ThreadingEntry.Block -> ends.addTimes(1, writeOutThreading(threadingBlock(entry.name)))
            is ThreadingEntry.Repeat -> ends.addTimes(entry.times, writeOutThreading(entry.of))
        }
    }
    return ends
}

/** The picks: what the weaver does to open the shed for each one. A pick is one pass of the weft. */
internal fun Draft.writeOutPicks(entries: List<PickEntry>): List<Shedding> {
    val picks = ArrayList<Shedding>()
    for (entry in entries) {
        when (entry) {
            is PickEntry.Treadles -> for (treadles in entry.picks) picks.add(Shedding.Treadles(treadles))
            is PickEntry.Lift -> for (shafts in entry.picks) picks.add(Shedding.Lift(shafts))
            is PickEntry.Heddles -> for (positions in entry.picks) picks.add(Shedding.Heddles(positions, entry.pickup))
            // A marker is a note to the weaver, and not a pick.
            is PickEntry.Marker -> {}
            is PickEntry.Block -> picks.addTimes(1, writeOutPicks(weavingBlock(entry.name)))
            is PickEntry.Repeat -> picks.addTimes(entry.times, writeOutPicks(entry.of))
        }
    }
    return picks
}

/** A color order: the color of each end or pick. */
internal fun writeOutColors(entries: List<ColorEntry>): List<ThreadColor> {
    val threads = ArrayList<ThreadColor>()
    for (entry in entries) {
        when (entry) {
            is ColorEntry.Threads -> threads.addTimes(entry.count, listOf(ThreadColor(entry.yarns, entry.sett)))
            is ColorEntry.Repeat -> threads.addTimes(entry.times, writeOutColors(entry.of))
        }
    }
    return threads
}

/** The pattern of a pick-up stick: whether each slot end goes over or under it. */
internal fun writeOutStick(entries: List<PickupEntry>): List<StickSide> {
    val sides = ArrayList<StickSide>()
    for (entry in entries) {
        when (entry) {
            is PickupEntry.Slots -> sides.addTimes(1, entry.stick)
            is PickupEntry.Repeat -> sides.addTimes(entry.times, writeOutStick(entry.of))
        }
    }
    return sides
}

private fun Draft.threadingBlock(name: String) = blocks?.threading.orEmpty().getValue(name)

private fun Draft.weavingBlock(name: String) = blocks?.weaving.orEmpty().getValue(name)

/** Adds all of [more] to the end of this list, [times] times. */
private fun <T> MutableList<T>.addTimes(times: Int, more: List<T>) {
    if (size + more.size.toLong() * times > MOST_THREADS) throw tooManyThreads()
    repeat(times) { addAll(more) }
}

internal fun tooManyThreads() = Wif2Exception("There are more than 100,000 ends or picks")
