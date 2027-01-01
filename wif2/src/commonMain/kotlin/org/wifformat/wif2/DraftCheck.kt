package org.wifformat.wif2

/**
 * The mistakes in the draft, or an empty list if there are none. With no
 * [errors][Wif2Diagnostic.Severity.ERROR], every end and pick can be worked out.
 *
 * Reading a draft does not do this, so that a draft can also be checked while someone changes it.
 */
public fun Draft.diagnostics(): List<Wif2Diagnostic> {
    val check = DraftCheck(this)
    check.warp()
    if (weft.pieces.isEmpty()) check.report.error("weft.pieces", "There are no pieces")
    weft.pieces.forEachIndexed { i, piece -> check.piece(piece, "weft.pieces[$i]") }
    check.theRest()
    return check.report.list.distinct()
}

internal class DraftCheck(private val draft: Draft) {
    val report = Report()

    private val shafts = (draft.loom as? Loom.Shaft)?.shafts
    private val heddles = (draft.loom as? Loom.RigidHeddle)?.heddles
    private val threadings = draft.threadings()
    private val pickLists = draft.pickLists()

    fun warp(): Report {
        val before = errors()
        threadings.checkBlocks(report, ::threadingEntry)
        threadings.check(draft.warp.threading, "warp.threading", report, ::threadingEntry)
        colors(draft.warp.colorOrder, "warp.colorOrder")
        if (errors() == before) {
            val ends = threadings.size(draft.warp.threading)
            val threads = colorOrders.size(draft.warp.colorOrder)
            if (notTooMany("warp", maxOf(ends, threads))) even("warp", "threading", ends, "color order", threads)
        }
        return report
    }

    fun piece(piece: Piece, where: String): Report {
        val before = errors()
        val tieup = piece.tieup ?: draft.tieup
        tieup?.let { tieup(it, if (piece.tieup != null) "$where.tieup" else "tieup") }
        // A block's treadles depend on the tie-up, so each piece checks the blocks with its own.
        val checkEntry = { entry: PickEntry, at: String -> pickEntry(entry, at, tieup) }
        pickLists.checkBlocks(report, checkEntry)
        if (piece.make < 1) report.error("$where.make", "The number to make is ${piece.make}; it must be at least 1")
        positive("$where.sett", piece.sett)
        positive("weft.sett", draft.weft.sett)
        if (piece.sections.isEmpty()) report.error("$where.sections", "There are no sections")
        piece.sections.forEachIndexed { i, section ->
            val at = "$where.sections[$i]"
            pickLists.check(section.picks, "$at.picks", report, checkEntry)
            colors(section.colorOrder, "$at.colorOrder")
            section.tabby?.let {
                pickLists.check(it.picks, "$at.tabby.picks", report, checkEntry)
                colors(it.colorOrder, "$at.tabby.colorOrder")
            }
            positive("$at.length", section.length)
            if (section.length != null && piece.sett == null && draft.weft.sett == null) {
                report.error("$at.length", "A length needs a sett for the weft, to work out how many picks it is")
            }
        }
        if (errors() == before) size(piece, where)
        return report
    }

    private fun size(piece: Piece, where: String) {
        var total = 0L
        piece.sections.forEachIndexed { i, section ->
            val at = "$where.sections[$i]"
            val sheds = pickLists.size(section.picks)
            val strands = colorOrders.size(section.colorOrder)
            val tabby = section.tabby?.let { maxOf(pickLists.size(it.picks), colorOrders.size(it.colorOrder)) } ?: 0
            if (!notTooMany(at, maxOf(sheds, strands, tabby))) return
            if (section.length == null) even(at, "picks", sheds, "color order", strands)
            total += draft.pickCount(piece, section, sheds.toInt(), strands.toInt()) * (if (section.tabby == null) 1 else 2)
        }
        notTooMany(where, total)
    }

    /** What the ends and picks do not depend on. */
    fun theRest() {
        val loom = draft.loom
        if (loom is Loom.Shaft) {
            if (loom.shafts < 1) report.error("loom.shafts", "The loom has ${loom.shafts} shafts")
            val treadles = loom.treadles
            val tied = draft.tieup.orEmpty().size
            if (treadles != null && tied > treadles) {
                report.warn("tieup", "The tie-up has $tied treadles, but the loom has $treadles")
            }
        }
        for ((name, pattern) in draft.pickups) pickup(pattern, "pickups.$name")
        positive("warp.sett", draft.warp.sett)
        draft.warp.floatingSelvedge?.let { yarn(it, "warp.floatingSelvedge") }
        draft.yarns.forEach { (id, yarn) -> color(yarn, "yarns.$id") }
        draft.colorways.forEachIndexed { i, colorway ->
            for ((id, yarn) in colorway.yarns) {
                color(yarn, "colorways[$i].yarns.$id")
                if (id !in draft.yarns) report.warn("colorways[$i].yarns.$id", "The draft has no yarn \"$id\" to replace")
            }
        }
    }

    private fun threadingEntry(entry: ThreadingEntry, at: String) {
        when (entry) {
            is ThreadingEntry.Ends -> if (needsShafts(at)) entry.shafts.filter { it != 0 }.forEach { shaft(it, at) }
            is ThreadingEntry.MultiShaftEnd -> if (needsShafts(at)) entry.shafts.forEach { shaft(it, at) }
            is ThreadingEntry.HeddleEnds -> if (needsHeddles(at)) entry.through.forEach { heddleCount(it.size, at) }
            is ThreadingEntry.Block, is ThreadingEntry.Repeat -> Unit
        }
    }

    private fun pickEntry(entry: PickEntry, at: String, tieup: List<List<Int>>?) {
        when (entry) {
            is PickEntry.Treadles -> if (needsShafts(at)) {
                val treadles = tieup.orEmpty().size
                if (tieup == null) report.error(at, "The picks use treadles, but there is no tie-up")
                else entry.picks.flatten().filter { it !in 1..treadles }.toSet()
                    .forEach { report.error(at, "Treadle $it is not in the tie-up, which has $treadles") }
            }
            is PickEntry.Lift -> if (needsShafts(at)) entry.picks.flatten().forEach { shaft(it, at) }
            is PickEntry.Heddles -> if (needsHeddles(at)) {
                entry.picks.forEach { heddleCount(it.size, at) }
                val name = entry.pickup
                val pattern = draft.pickups[name]
                if (pattern != null) pickup(pattern, "pickups.$name")
                else if (name != null) report.error(at, "There is no pick-up stick \"$name\"")
            }
            is PickEntry.Block, is PickEntry.Repeat -> Unit
        }
    }

    private fun pickup(pattern: List<PickupEntry>, where: String) {
        val before = errors()
        pickupPatterns.check(pattern, where, report) { _, _ -> }
        if (errors() == before) notTooMany(where, pickupPatterns.size(pattern))
    }

    private fun colors(order: List<ColorEntry>, where: String) = colorOrders.check(order, where, report) { entry, at ->
        if (entry is ColorEntry.Threads) {
            if (entry.yarns.isEmpty()) report.error(at, "The entry has no yarn")
            entry.yarns.forEach { yarn(it, at) }
            positive(at, entry.spacing)
        }
    }

    private fun tieup(tieup: List<List<Int>>, where: String) =
        tieup.forEachIndexed { i, tied -> tied.forEach { shaft(it, "$where[$i]") } }

    private fun shaft(shaft: Int, at: String) {
        if (shafts != null && shaft !in 1..shafts) report.error(at, "Shaft $shaft is not on the loom, which has $shafts")
    }

    private fun yarn(id: String, at: String) {
        if (id !in draft.yarns) report.error(at, "There is no yarn \"$id\"")
    }

    private fun color(yarn: Yarn, at: String) {
        val color = yarn.color ?: return
        if (!COLOR.matches(color)) report.warn(at, "\"$color\" is not a color such as #1F3A6B")
    }

    private fun needsShafts(at: String): Boolean {
        if (shafts == null) report.error(at, "This entry is for a loom with shafts")
        return shafts != null
    }

    private fun needsHeddles(at: String): Boolean {
        if (heddles == null) report.error(at, "This entry is for a rigid-heddle loom")
        return heddles != null
    }

    private fun heddleCount(count: Int, at: String) {
        if (count != heddles) report.error(at, "An end or pick is given for $count heddles, but the loom has $heddles")
    }

    private fun positive(at: String, value: Double?) {
        if (value != null && !(value > 0)) report.error(at, "It is $value; it must be more than 0")
    }

    private fun notTooMany(where: String, count: Long): Boolean {
        if (count > MOST_THREADS) report.error(where, "There are more than $MOST_THREADS ends or picks")
        return count <= MOST_THREADS
    }

    private fun even(where: String, a: String, aSize: Long, b: String, bSize: Long) {
        if (maxOf(aSize, bSize) % minOf(aSize, bSize) != 0L) {
            report.warn(where, "The $a ($aSize) and the $b ($bSize) do not come out even")
        }
    }

    private fun errors() = report.list.count { it.severity == Wif2Diagnostic.Severity.ERROR }
}

private val COLOR = Regex("#[0-9a-fA-F]{6}")
