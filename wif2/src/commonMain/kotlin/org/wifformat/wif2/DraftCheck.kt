package org.wifformat.wif2

/**
 * The mistakes in the draft, or an empty list if there are none. With no
 * [errors][Wif2Diagnostic.Severity.ERROR], a program can work out every end and pick.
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

/**
 * Looks for the mistakes in a draft. In every function here, `at` or `where` is the place in the file, for the
 * message.
 */
internal class DraftCheck(private val draft: Draft) {
    val report = Report()

    /** How many shafts the loom has, or `null` if it is a rigid-heddle loom. */
    private val shafts: Int? = (draft.loom as? Loom.Shaft)?.shafts

    /** How many heddles a rigid-heddle loom has, or `null` if the loom has shafts. */
    private val heddles: Int? = (draft.loom as? Loom.RigidHeddle)?.heddles

    private val threadingBlocks = draft.blocks?.threading.orEmpty()
    private val weavingBlocks = draft.blocks?.weaving.orEmpty()

    /** How many levels of repeats are inside each block. */
    private val levelsInThreadingBlock = threadingBlocks.associate { it.name to threadingLevels(it.of) }
    private val levelsInWeavingBlock = weavingBlocks.associate { it.name to pickLevels(it.of) }

    private val yarnsById = draft.yarns.associateBy { it.id }

    // ---- The warp and the pieces. Nothing is counted until the lists have no errors. ----

    fun warp() {
        val errorsBefore = errorCount()
        threadingBlocks.forEachIndexed { i, block -> threading(block.of, "blocks.threading[$i].of", inBlock = true) }
        threading(draft.warp.threading, "warp.threading")
        colors(draft.warp.colorOrder, "warp.colorOrder")
        if (errorCount() > errorsBefore) return

        val ends = draft.countEnds(draft.warp.threading)
        val colors = countColors(draft.warp.colorOrder)
        when {
            ends == 0L -> report.error("warp.threading", "There are no ends on the shafts or heddles")
            maxOf(ends, colors) > MOST_THREADS -> tooMany("warp")
            else -> warnIfUneven("warp", "threading", ends, colors)
        }
    }

    fun piece(piece: Piece, where: String) {
        val errorsBefore = errorCount()
        val tieup = piece.tieup ?: draft.tieup
        if (tieup != null) tieup(tieup, if (piece.tieup != null) "$where.tieup" else "tieup")
        // The treadles in a block depend on the tie-up, so each piece checks the blocks with its own.
        weavingBlocks.forEachIndexed { i, block -> picks(block.of, "blocks.weaving[$i].of", tieup, inBlock = true) }
        if (piece.make < 1) report.error("$where.make", "The number to make is ${piece.make}; it must be at least 1")
        positive(piece.sett, "$where.sett")
        positive(draft.weft.sett, "weft.sett")
        if (piece.sections.isEmpty()) report.error("$where.sections", "There are no sections")
        piece.sections.forEachIndexed { i, section -> section(section, piece, tieup, "$where.sections[$i]") }
        if (errorCount() > errorsBefore) return

        var total = 0L
        piece.sections.forEachIndexed { i, section -> total += pickCount(section, "$where.sections[$i]") }
        if (total > MOST_THREADS) tooMany(where)
    }

    private fun section(section: Section, piece: Piece, tieup: List<List<Int>>?, where: String) {
        picks(section.picks, "$where.picks", tieup)
        colors(section.colorOrder, "$where.colorOrder")
        val tabby = section.tabby
        if (tabby != null) {
            picks(tabby.picks, "$where.tabby.picks", tieup)
            colors(tabby.colorOrder, "$where.tabby.colorOrder")
        }
        positive(section.length, "$where.length")
        positive(section.sett, "$where.sett")
        if (section.length != null && section.sett == null && piece.sett == null && draft.weft.sett == null) {
            report.error("$where.length", "A length needs a sett for the weft, to estimate how many times to weave the picks")
        }
        val times = section.times
        if (times != null && times !in 1..MOST_TIMES) report.error("$where.times", "It is $times; it must be from 1 to 10,000")
        if (section.length != null && times == null) {
            report.error("$where.times", "A section with a length must also say about how many times to weave the picks")
        }
    }

    /** How many picks the section has, with its tabby picks. */
    private fun pickCount(section: Section, where: String): Long {
        val sheds = draft.countPicks(section.picks)
        val colors = countColors(section.colorOrder)
        if (sheds == 0L) return noPicks("$where.picks")
        // One list that is too long is too many, even if the section has `times` and stops before the end of it.
        if (maxOf(sheds, colors) > MOST_THREADS) return maxOf(sheds, colors)
        // With `times`, the color order stops wherever the section ends, so it does not have to come out even.
        if (section.times == null) warnIfUneven(where, "picks", sheds, colors)
        val count = patternPickCount(section, sheds, colors)

        val tabby = section.tabby ?: return count
        val tabbySheds = draft.countPicks(tabby.picks)
        val tabbyColors = countColors(tabby.colorOrder)
        if (tabbySheds == 0L) return noPicks("$where.tabby.picks")
        if (maxOf(tabbySheds, tabbyColors) > MOST_THREADS) return maxOf(tabbySheds, tabbyColors)
        return count * 2
    }

    /** Reports a list that has only markers in it. */
    private fun noPicks(where: String): Long {
        report.error(where, "There are no picks")
        return 0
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
        draft.pickups.forEachIndexed { i, stick -> pickupStick(stick, "pickups[$i].of") }
        sameTwice(draft.pickups.map { it.name }, "pickups", "pick-up stick has the same name")
        sameTwice(threadingBlocks.map { it.name }, "blocks.threading", "block has the same name")
        sameTwice(weavingBlocks.map { it.name }, "blocks.weaving", "block has the same name")
        positive(draft.warp.sett, "warp.sett")
        draft.warp.reeds.forEachIndexed { i, reed -> reed(reed, "warp.reeds[$i]") }
        val space = draft.weft.spaceBetween
        if (space != null && !(space >= 0)) report.error("weft.spaceBetween", "It is $space; it cannot be less than 0")
        sameTwice(draft.yarns.map { it.id }, "yarns", "yarn has the same id")
        draft.yarns.forEachIndexed { i, yarn ->
            hexColor(yarn.color, "yarns[$i]")
            hexColor(yarn.screenColor, "yarns[$i]")
            strands(yarn, yarnsById, "yarns[$i]")
        }
        draft.colorways.forEachIndexed { i, colorway ->
            val changed = colorway.yarns.associateBy { it.id }
            val unchanged = yarnsById - changed.keys
            sameTwice(colorway.yarns.map { it.id }, "colorways[$i].yarns", "yarn has the same id")
            colorway.yarns.forEachIndexed { j, yarn ->
                val at = "colorways[$i].yarns[$j]"
                hexColor(yarn.color, at)
                hexColor(yarn.screenColor, at)
                strands(yarn, unchanged + changed, at)
                if (yarn.strands != null && unchanged.values.any { yarn.id in it.strands.orEmpty() }) {
                    report.error(at, "It is a strand of another yarn, so it cannot have strands of its own")
                }
                if (yarn.id !in yarnsById) report.warn(at, "The draft has no yarn \"${yarn.id}\" to replace")
            }
        }
    }

    // ---- The kinds of list. `level` is how many repeats the list is inside. ----

    private fun threading(entries: List<ThreadingEntry>, where: String, level: Int = 0, inBlock: Boolean = false) {
        if (entries.isEmpty()) report.error(where, "The list is empty")
        entries.forEachIndexed { i, entry ->
            val at = "$where[$i]"
            when (entry) {
                is ThreadingEntry.Ends -> {
                    notEmpty(entry.shafts, at)
                    if (needsShafts(at)) for (shaft in entry.shafts) shaft(shaft, at)
                }
                is ThreadingEntry.MultiShaftEnd -> if (needsShafts(at)) for (shaft in entry.shafts) shaft(shaft, at)
                is ThreadingEntry.HeddleEnds -> {
                    notEmpty(entry.through, at)
                    if (needsHeddles(at)) for (places in entry.through) oneForEachHeddle(places, at)
                }
                is ThreadingEntry.FloatingSelvedge -> {
                    yarn(entry.yarn, at)
                    val atTheEdge = level == 0 && !inBlock && (i == 0 || i == entries.lastIndex)
                    if (!atTheEdge) report.error(at, "A floating selvedge must be the first or the last entry of the warp's threading")
                }
                is ThreadingEntry.Marker -> hexColor(entry.color, at)
                is ThreadingEntry.Block -> block(entry.name, levelsInThreadingBlock, "blocks.threading", level, inBlock, at)
                is ThreadingEntry.Repeat -> {
                    repeat(entry.times, level + 1, at)
                    threading(entry.of, "$at.of", level + 1, inBlock)
                }
            }
        }
    }

    private fun picks(entries: List<PickEntry>, where: String, tieup: List<List<Int>>?, level: Int = 0, inBlock: Boolean = false) {
        if (entries.isEmpty()) report.error(where, "The list is empty")
        entries.forEachIndexed { i, entry ->
            val at = "$where[$i]"
            when (entry) {
                is PickEntry.Treadles -> {
                    notEmpty(entry.picks, at)
                    if (needsShafts(at)) treadles(entry.picks.flatten().distinct(), tieup, at)
                }
                is PickEntry.Lift -> {
                    notEmpty(entry.picks, at)
                    if (needsShafts(at)) for (shaft in entry.picks.flatten()) shaft(shaft, at)
                }
                is PickEntry.Heddles -> {
                    notEmpty(entry.picks, at)
                    if (needsHeddles(at)) {
                        for (positions in entry.picks) oneForEachHeddle(positions, at)
                        if (entry.pickup != null && draft.pickups.none { it.name == entry.pickup }) {
                            report.error(at, "There is no pick-up stick \"${entry.pickup}\"")
                        }
                    }
                }
                is PickEntry.Marker -> hexColor(entry.color, at)
                is PickEntry.Block -> block(entry.name, levelsInWeavingBlock, "blocks.weaving", level, inBlock, at)
                is PickEntry.Repeat -> {
                    repeat(entry.times, level + 1, at)
                    picks(entry.of, "$at.of", tieup, level + 1, inBlock)
                }
            }
        }
    }

    private fun colors(entries: List<ColorEntry>, where: String, level: Int = 0) {
        if (entries.isEmpty()) report.error(where, "The list is empty")
        entries.forEachIndexed { i, entry ->
            val at = "$where[$i]"
            when (entry) {
                is ColorEntry.Threads -> {
                    yarn(entry.yarn, at)
                    if (entry.count !in 1..MOST_TIMES) report.error(at, "The count is ${entry.count}; it must be from 1 to 10,000")
                    positive(entry.sett, at)
                }
                is ColorEntry.Repeat -> {
                    repeat(entry.times, level + 1, at)
                    colors(entry.of, "$at.of", level + 1)
                }
            }
        }
    }

    private fun stick(entries: List<PickupEntry>, where: String, level: Int = 0) {
        if (entries.isEmpty()) report.error(where, "The list is empty")
        entries.forEachIndexed { i, entry ->
            val at = "$where[$i]"
            when (entry) {
                is PickupEntry.Slots -> notEmpty(entry.stick, at)
                is PickupEntry.Repeat -> {
                    repeat(entry.times, level + 1, at)
                    stick(entry.of, "$at.of", level + 1)
                }
            }
        }
    }

    private fun pickupStick(stick: PickupStick, where: String) {
        val errorsBefore = errorCount()
        stick(stick.of, where)
        if (errorCount() == errorsBefore && countSlots(stick.of) > MOST_THREADS) tooMany(where)
    }

    private fun sley(entries: List<SleyEntry>, where: String, level: Int = 0) {
        if (entries.isEmpty()) report.error(where, "The list is empty")
        entries.forEachIndexed { i, entry ->
            val at = "$where[$i]"
            when (entry) {
                is SleyEntry.Dents -> {
                    notEmpty(entry.ends, at)
                    if (entry.ends.any { it < 0 }) report.error(at, "A dent cannot have fewer than 0 ends")
                }
                is SleyEntry.Repeat -> {
                    repeat(entry.times, level + 1, at)
                    sley(entry.of, "$at.of", level + 1)
                }
            }
        }
    }

    private fun reed(reed: Reed, where: String) {
        positive(reed.dents, "$where.dents")
        val errorsBefore = errorCount()
        sley(reed.sley, "$where.sley")
        if (errorCount() == errorsBefore && countSleyed(reed.sley) == 0L) report.error("$where.sley", "Every dent is empty")
    }

    // ---- Repeats and blocks ----

    private fun repeat(times: Int, level: Int, at: String) {
        if (times !in 1..MOST_TIMES) report.error(at, "The repeat is $times times; it must be from 1 to 10,000")
        if (level > MOST_REPEAT_LEVELS) tooDeep(at)
    }

    private fun block(name: String, levelsInBlock: Map<String, Int>, blocksWhere: String, level: Int, inBlock: Boolean, at: String) {
        val levels = levelsInBlock[name]
        when {
            inBlock -> report.error(at, "A block cannot have another block in it")
            levels == null -> report.error(at, "There is no block \"$name\" in $blocksWhere")
            // If the block is too deep by itself, that is reported where the block is.
            levels <= MOST_REPEAT_LEVELS && level + levels > MOST_REPEAT_LEVELS -> tooDeep(at)
        }
    }

    private fun tooDeep(at: String) =
        report.error(at, "A repeat can have another repeat inside it, but no deeper. The repeats in a block count too")

    private fun threadingLevels(entries: List<ThreadingEntry>): Int =
        entries.maxOfOrNull { if (it is ThreadingEntry.Repeat) 1 + threadingLevels(it.of) else 0 } ?: 0

    private fun pickLevels(entries: List<PickEntry>): Int =
        entries.maxOfOrNull { if (it is PickEntry.Repeat) 1 + pickLevels(it.of) else 0 } ?: 0

    // ---- Single values ----

    private fun tieup(tieup: List<List<Int>>, where: String) =
        tieup.forEachIndexed { i, tied -> for (shaft in tied) shaft(shaft, "$where[$i]") }

    private fun treadles(treadles: List<Int>, tieup: List<List<Int>>?, at: String) {
        if (tieup == null) return report.error(at, "The picks use treadles, but there is no tie-up")
        for (treadle in treadles) {
            if (treadle !in 1..tieup.size) {
                report.error(at, "Treadle $treadle is not in the tie-up, which has ${tieup.size}")
            } else if (tieup[treadle - 1].isEmpty()) {
                report.warn(at, "Treadle $treadle is pressed, but it is not tied to any shaft")
            }
        }
    }

    private fun shaft(shaft: Int, at: String) {
        if (shafts != null && shaft !in 1..shafts) report.error(at, "Shaft $shaft is not on the loom, which has $shafts")
    }

    private fun yarn(id: String, at: String) {
        if (id !in yarnsById) report.error(at, "There is no yarn \"$id\"")
    }

    /** Reports each of [names] that is in the list more than once. Everything that uses a name needs to find just one. */
    private fun sameTwice(names: List<String>, where: String, another: String) {
        val seen = HashSet<String>()
        names.forEachIndexed { i, name -> if (!seen.add(name)) report.error("$where[$i]", "Another $another, \"$name\"") }
    }

    private fun strands(yarn: Yarn, yarns: Map<String, Yarn>, at: String) {
        val strands = yarn.strands ?: return
        if (strands.size < 2) report.error(at, "Strands that are held together are at least 2, but it has ${strands.size}")
        for (id in strands) {
            yarn(id, at)
            if (yarns[id]?.strands != null) report.error(at, "The strand \"$id\" has strands of its own")
        }
    }

    private fun hexColor(color: String?, at: String) {
        if (color != null && !COLOR.matches(color)) report.warn(at, "\"$color\" is not a color such as #1F3A6B")
    }

    private fun needsShafts(at: String): Boolean {
        if (shafts == null) report.error(at, "This entry is for a loom with shafts")
        return shafts != null
    }

    private fun needsHeddles(at: String): Boolean {
        if (heddles == null) report.error(at, "This entry is for a rigid-heddle loom")
        return heddles != null
    }

    private fun oneForEachHeddle(given: List<*>, at: String) {
        if (given.size != heddles) report.error(at, "An end or pick is given for ${given.size} heddles, but the loom has $heddles")
    }

    private fun notEmpty(list: List<*>, at: String) {
        if (list.isEmpty()) report.error(at, "The entry is empty")
    }

    private fun positive(value: Double?, at: String) {
        if (value != null && !(value > 0)) report.error(at, "It is $value; it must be more than 0")
    }

    /** Warns if a list and its color order do not come out even: the shorter must fit into the longer a whole number of times. */
    private fun warnIfUneven(where: String, name: String, size: Long, colors: Long) {
        if (maxOf(size, colors) % minOf(size, colors) != 0L) {
            report.warn(where, "The $name ($size) and the color order ($colors) do not come out even")
        }
    }

    private fun tooMany(at: String) = report.error(at, "There are more than 100,000 ends or picks")

    private fun errorCount() = report.list.count { it.severity == Wif2Diagnostic.Severity.ERROR }
}

private val COLOR = Regex("#[0-9a-fA-F]{6}")
