package org.wifformat.wif2

import kotlin.math.floor

/*
 * Works out the cloth from a draft, by the rules in the WIF 2 guide:
 * https://developer.wif-format.org/v2/wif-format_v2_guide.html#the-rules
 *
 * The guide has an example worked out by hand. WorkedExampleTest checks that this code gives the same.
 */

/** One end of the warp, with every repeat and block written out. An end is one thread of the warp. */
public data class WarpEnd(
    /** The shafts it is on: usually one, and none on a rigid heddle. */
    val shafts: List<Int>,
    /** Where it goes in each heddle of a rigid-heddle loom, back to front. Empty on a loom with shafts. */
    val through: List<HeddlePlace>,
    /** The ids of the yarns it is made of: see [ColorEntry.Threads.yarns]. */
    val yarns: List<String>,
    /** Its own sett, if it does not follow the warp's. */
    val sett: Double? = null,
)

/** What the weaver does to open the shed for a pick. The shed is the gap that the weft goes through. */
public sealed interface Shedding {
    /** Press these treadles. */
    public data class Treadles(val treadles: List<Int>) : Shedding

    /** Lift these shafts. */
    public data class Lift(val shafts: List<Int>) : Shedding

    /** Put each heddle, back to front, in this position, and use the stick named [pickup] if there is one. */
    public data class Heddles(val positions: List<HeddlePosition>, val pickup: String? = null) : Shedding
}

/** One pick, with every repeat and block written out. A pick is one pass of the weft. */
public data class Pick(
    val shedding: Shedding,
    /** The ids of the yarns to throw: see [ColorEntry.Threads.yarns]. */
    val yarns: List<String>,
    /** Its own sett or its section's, if it does not follow the piece's. */
    val sett: Double? = null,
    /** Which of the [Piece.sections] it is in, from 0. */
    val section: Int = 0,
    /** Whether it is one of the section's [Tabby] picks. */
    val isTabby: Boolean = false,
)

/**
 * Every end of the warp that goes through a heddle, starting with the end nearest the tie-up. Floating selvedges
 * and markers are not included: see [ThreadingEntry.FloatingSelvedge] and [ThreadingEntry.Marker].
 *
 * @throws Wif2Exception if the warp has an error: see [diagnostics]
 */
@Throws(Wif2Exception::class)
public fun Draft.warpEnds(): List<WarpEnd> {
    DraftCheck(this).warp().throwFirstError()
    val places = writeOutThreading(warp.threading)
    val colors = writeOutColors(warp.colorOrder)

    // The shorter list starts over until the longer one is finished.
    val count = maxOf(places.size, colors.size)
    return List(count) { i ->
        val place = places[i % places.size]
        val color = colors[i % colors.size]
        WarpEnd(place.shafts, place.through, color.yarns, color.sett)
    }
}

/**
 * Every pick of [piece], in the order they are woven. It is one of the draft's pieces, or a changed copy of one.
 *
 * @throws Wif2Exception if the piece has an error: see [diagnostics]
 */
@Throws(Wif2Exception::class)
public fun Draft.picks(piece: Piece): List<Pick> {
    DraftCheck(this).piece(piece, "piece").throwFirstError()
    val all = ArrayList<Pick>()
    for ((number, section) in piece.sections.withIndex()) {
        all.addAll(sectionPicks(piece, section, number))
    }
    return all
}

/** The picks of one section. Its lists begin again here, whatever the section before it did. */
private fun Draft.sectionPicks(piece: Piece, section: Section, number: Int): List<Pick> {
    val sheds = writeOutPicks(section.picks)
    val colors = writeOutColors(section.colorOrder)
    val count = patternPickCount(piece, section, sheds.size, colors.size).toInt()
    val pattern = List(count) { i ->
        val color = colors[i % colors.size]
        Pick(sheds[i % sheds.size], color.yarns, color.sett ?: section.sett, number)
    }
    val tabby = section.tabby ?: return pattern

    // Tabby is plain weave. One tabby pick goes with each pattern pick, and holds it in place.
    val tabbySheds = writeOutPicks(tabby.picks)
    val tabbyColors = writeOutColors(tabby.colorOrder)
    val both = ArrayList<Pick>()
    for ((i, patternPick) in pattern.withIndex()) {
        val color = tabbyColors[i % tabbyColors.size]
        val tabbyPick = Pick(tabbySheds[i % tabbySheds.size], color.yarns, color.sett ?: section.sett, number, isTabby = true)
        if (tabby.first) {
            both.add(tabbyPick)
            both.add(patternPick)
        } else {
            both.add(patternPick)
            both.add(tabbyPick)
        }
    }
    return both
}

/**
 * How many picks [section] has, without its tabby picks.
 *
 * @param sheds how many picks are in its list of picks, written out
 * @param colors how many are in its color order, written out
 */
internal fun Draft.patternPickCount(piece: Piece, section: Section, sheds: Int, colors: Int): Long {
    val length = section.length ?: return maxOf(sheds, colors).toLong()
    // The sett is how many picks there are in an inch (or a centimeter).
    val sett = section.sett ?: piece.sett ?: weft.sett ?: return sheds.toLong()

    // Weave the whole list as many times as comes closest to the length. Tabby doubles the picks.
    val picksInOneRepeat = if (section.tabby == null) sheds else sheds * 2
    val repeats = length * sett / picksInOneRepeat
    // A half rounds up. The tiny addition is for a length such as 0.35, which is not stored exactly.
    val rounded = floor(repeats + 0.5 + 0.000000001)
    return rounded.coerceIn(1.0, MOST_THREADS + 1.0).toLong() * sheds
}

/**
 * Which ends are raised for each pick of [piece]: `raisedEnds(piece)[pick][end]`, in the order of [picks]
 * and [warpEnds]. A raised end is over the weft.
 *
 * Do not change the arrays: picks that open the same shed share one.
 *
 * @throws Wif2Exception if the warp or the piece has an error: see [diagnostics]
 */
@Throws(Wif2Exception::class)
public fun Draft.raisedEnds(piece: Piece): List<BooleanArray> {
    val ends = warpEnds()
    // A piece has many picks but few different sheds, so each shed is worked out only once.
    val done = HashMap<Shedding, BooleanArray>()
    return picks(piece).map { pick ->
        done.getOrPut(pick.shedding) {
            when (val shedding = pick.shedding) {
                is Shedding.Treadles -> raisedByShafts(shaftsTiedTo(shedding.treadles, piece), ends)
                is Shedding.Lift -> raisedByShafts(shedding.shafts, ends)
                is Shedding.Heddles -> raisedByHeddles(shedding, ends)
            }
        }
    }
}

/** The tie-up says which shafts each treadle moves. The first treadle is number 1. */
private fun Draft.shaftsTiedTo(treadles: List<Int>, piece: Piece): List<Int> {
    val tieup = piece.tieup ?: tieup.orEmpty()
    return treadles.flatMap { treadle -> tieup[treadle - 1] }
}

/** On a loom with a rising shed, the shafts that move go up. With a sinking shed they go down, and the others stay up. */
private fun Draft.raisedByShafts(moved: List<Int>, ends: List<WarpEnd>): BooleanArray {
    val sinking = (loom as? Loom.Shaft)?.shed == Shed.SINKING
    return BooleanArray(ends.size) { i ->
        val moves = ends[i].shafts.any { shaft -> shaft in moved }
        if (sinking) !moves else moves
    }
}

/**
 * On a rigid-heddle loom, every end goes through a hole or a slot. The heddle carries the ends in its holes up
 * or down. The ends in the slots stay where they are.
 */
private fun Draft.raisedByHeddles(shedding: Shedding.Heddles, ends: List<WarpEnd>): BooleanArray {
    val raised = BooleanArray(ends.size) { i ->
        when {
            HeddlePosition.UP in shedding.positions -> isInHole(ends[i], HeddlePosition.UP, shedding)
            // The ends in the holes go down, which leaves the others on top.
            HeddlePosition.DOWN in shedding.positions -> !isInHole(ends[i], HeddlePosition.DOWN, shedding)
            else -> false
        }
    }
    if (shedding.pickup == null) return raised

    // A pick-up stick also raises the slot ends that ride over it. Its pattern counts only the slot ends.
    val stick = writeOutStick(pickups.getValue(shedding.pickup))
    var slotEnd = 0
    for ((i, end) in ends.withIndex()) {
        val onlyInSlots = end.through.all { it == HeddlePlace.SLOT }
        if (!onlyInSlots) continue
        if (stick[slotEnd % stick.size] == StickSide.OVER) raised[i] = true
        slotEnd++
    }
    return raised
}

/** Whether [end] is in a hole of a heddle that is in this [position]. */
private fun isInHole(end: WarpEnd, position: HeddlePosition, shedding: Shedding.Heddles): Boolean =
    end.through.withIndex().any { (heddle, place) -> place == HeddlePlace.HOLE && shedding.positions[heddle] == position }

private fun Report.throwFirstError() {
    val error = list.find { it.severity == Wif2Diagnostic.Severity.ERROR } ?: return
    throw Wif2Exception("${error.message} (${error.path})")
}
