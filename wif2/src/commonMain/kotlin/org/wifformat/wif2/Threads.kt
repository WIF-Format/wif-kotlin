package org.wifformat.wif2

import kotlin.math.floor

/** One end of the warp, with every repeat and block written out. */
public data class WarpEnd(
    /** The shafts it is on: usually one, and none on a rigid heddle. */
    val shafts: List<Int>,
    /** Where it goes in each heddle of a rigid-heddle loom, back to front. Empty on a loom with shafts. */
    val through: List<HeddlePlace>,
    /** The ids of the yarns it is made of: see [ColorEntry.Threads.yarns]. */
    val yarns: List<String>,
    /** Its own spacing, if it does not follow the sett. */
    val spacing: Double? = null,
)

/** What the weaver does to open the shed for a pick. */
public sealed interface Shedding {
    /** Press these treadles. */
    public data class Treadles(val treadles: List<Int>) : Shedding

    /** Lift these shafts. */
    public data class Lift(val shafts: List<Int>) : Shedding

    /** Put each heddle, back to front, in this position, and use the stick named [pickup] if there is one. */
    public data class Heddles(val positions: List<HeddlePosition>, val pickup: String? = null) : Shedding
}

/** One pick, with every repeat and block written out. */
public data class Pick(
    val shedding: Shedding,
    /** The ids of the yarns to throw: see [ColorEntry.Threads.yarns]. */
    val yarns: List<String>,
    /** Its own spacing, if it does not follow the sett. */
    val spacing: Double? = null,
    /** Which of the [Piece.sections] it is in, from 0. */
    val section: Int = 0,
    /** Whether it is one of the section's [Tabby] picks. */
    val isTabby: Boolean = false,
)

/**
 * Every end of the warp, starting with the end nearest the tie-up. The floating selvedges are not included.
 *
 * @throws Wif2Exception if the warp has an error: see [diagnostics]
 */
@Throws(Wif2Exception::class)
public fun Draft.warpEnds(): List<WarpEnd> {
    DraftCheck(this).warp().throwFirstError()
    val places = threadings().writeOut(warp.threading)
    val strands = colorOrders.writeOut(warp.colorOrder)
    return List(maxOf(places.size, strands.size)) {
        val place = places.startingOver(it)
        val strand = strands.startingOver(it)
        WarpEnd(place.shafts, place.through, strand.yarns, strand.spacing)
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
    val lists = pickLists()
    return piece.sections.flatMapIndexed { index, section ->
        val sheds = lists.writeOut(section.picks)
        val strands = colorOrders.writeOut(section.colorOrder)
        val count = pickCount(piece, section, sheds.size, strands.size).toInt()
        val picks = List(count) {
            val strand = strands.startingOver(it)
            Pick(sheds.startingOver(it), strand.yarns, strand.spacing, index)
        }
        val tabby = section.tabby ?: return@flatMapIndexed picks
        val tabbySheds = lists.writeOut(tabby.picks)
        val tabbyStrands = colorOrders.writeOut(tabby.colorOrder)
        picks.flatMapIndexed { i, pick ->
            val strand = tabbyStrands.startingOver(i)
            val tabbyPick = Pick(tabbySheds.startingOver(i), strand.yarns, strand.spacing, index, isTabby = true)
            if (tabby.first) listOf(tabbyPick, pick) else listOf(pick, tabbyPick)
        }
    }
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
    val sheds = HashMap<Shedding, BooleanArray>()
    return picks(piece).map { pick -> sheds.getOrPut(pick.shedding) { raised(pick.shedding, ends, piece) } }
}

private fun Draft.raised(shedding: Shedding, ends: List<WarpEnd>, piece: Piece): BooleanArray {
    if (shedding is Shedding.Heddles) return raised(shedding, ends)
    val shafts = shaftsMoved(shedding, piece)
    val rising = (loom as? Loom.Shaft)?.shed != Shed.SINKING
    return BooleanArray(ends.size) { end -> ends[end].shafts.any { it in shafts } == rising }
}

/** The shafts that the treadles or the lift plan move, up or down. */
private fun Draft.shaftsMoved(shedding: Shedding, piece: Piece): Set<Int> = when (shedding) {
    is Shedding.Lift -> shedding.shafts.toSet()
    is Shedding.Treadles -> shedding.treadles.flatMapTo(LinkedHashSet()) { (piece.tieup ?: tieup).orEmpty()[it - 1] }
    is Shedding.Heddles -> emptySet()
}

private fun Draft.raised(shedding: Shedding.Heddles, ends: List<WarpEnd>): BooleanArray {
    val positions = shedding.positions
    fun WarpEnd.inHole(position: HeddlePosition) =
        positions.indices.any { positions[it] == position && through.getOrNull(it) == HeddlePlace.HOLE }

    val raised = BooleanArray(ends.size) {
        when {
            HeddlePosition.UP in positions -> ends[it].inHole(HeddlePosition.UP)
            HeddlePosition.DOWN in positions -> !ends[it].inHole(HeddlePosition.DOWN)
            else -> false
        }
    }
    if (shedding.pickup != null) {
        val stick = pickupPatterns.writeOut(pickups.getValue(shedding.pickup))
        ends.indices.filter { end -> ends[end].through.all { it == HeddlePlace.SLOT } }.forEachIndexed { slot, end ->
            if (stick.startingOver(slot) == StickSide.OVER) raised[end] = true
        }
    }
    return raised
}

/** How many picks [section] has, without its tabby picks. */
internal fun Draft.pickCount(piece: Piece, section: Section, sheds: Int, strands: Int): Long {
    val length = section.length ?: return maxOf(sheds, strands).toLong()
    val sett = piece.sett ?: weft.sett ?: return sheds.toLong()
    val perRepeat = sheds * (if (section.tabby == null) 1.0 else 2.0)
    // A half rounds up. The tiny addition is for a length such as 0.35, which is not stored exactly.
    val repeats = floor(length * sett / perRepeat + 0.5 + 1e-9).coerceIn(1.0, MOST_THREADS + 1.0)
    return repeats.toLong() * sheds
}

private fun <T> List<T>.startingOver(index: Int): T = this[index % size]

private fun Report.throwFirstError() {
    list.find { it.severity == Wif2Diagnostic.Severity.ERROR }?.let { throw Wif2Exception("${it.message} (${it.path})") }
}
