package org.wifformat.wif2

/** An entry in any of the four kinds of list, seen as one of three things. */
internal sealed interface Node<out E, out T> {
    /** [items] in a row, all of them [times] times. */
    class Items<T>(val items: List<T>, val times: Int = 1) : Node<Nothing, T>
    class Repeat<E>(val times: Int, val of: List<E>) : Node<E, Nothing>
    class Block(val name: String) : Node<Nothing, Nothing>
}

/**
 * Writes out lists that have brackets and blocks in them.
 *
 * @param blocks the blocks an entry can name
 * @param blocksWhere where they are in the file
 */
internal class Bracketed<E, T>(
    private val blocks: Map<String, List<E>>,
    private val blocksWhere: String,
    private val node: (E) -> Node<E, T>,
) {
    private val blockSizes = HashMap<String, Long>()

    /** How many items [entries] writes out to, without doing it. Stops counting just past [MOST_THREADS]. */
    fun size(entries: List<E>): Long = entries.fold(0L) { sum, entry ->
        minOf(sum + when (val n = node(entry)) {
            is Node.Items -> n.items.size.toLong() * n.times
            is Node.Repeat -> size(n.of) * n.times
            is Node.Block -> blockSizes.getOrPut(n.name) { size(blocks.getValue(n.name)) }
        }, MOST_THREADS + 1L)
    }

    fun writeOut(entries: List<E>): List<T> = ArrayList<T>().also { writeOut(entries, it) }

    private fun writeOut(entries: List<E>, out: MutableList<T>) {
        for (entry in entries) when (val n = node(entry)) {
            is Node.Items -> repeat(n.times) { out += n.items }
            is Node.Repeat -> repeat(n.times) { writeOut(n.of, out) }
            is Node.Block -> writeOut(blocks.getValue(n.name), out)
        }
    }

    /** Reports what is wrong with [entries], and calls [checkEntry] for each one that is not a repeat or a block. */
    fun check(entries: List<E>, where: String, report: Report, checkEntry: (E, String) -> Unit) {
        if (entries.isEmpty()) report.error(where, "The list is empty")
        entries.forEachIndexed { i, entry ->
            val at = "$where[$i]"
            when (val n = node(entry)) {
                is Node.Items -> {
                    if (n.items.isEmpty()) report.error(at, "The entry is empty")
                    if (n.times < 1) report.error(at, "The count is ${n.times}; it must be at least 1")
                    checkEntry(entry, at)
                }
                is Node.Repeat -> {
                    if (n.times < 1) report.error(at, "The repeat is ${n.times} times; it must be at least 1")
                    check(n.of, "$at.of", report, checkEntry)
                }
                is Node.Block -> if (n.name !in blocks) report.error(at, "There is no block \"${n.name}\" in $blocksWhere")
            }
        }
    }

    /** [check]s every block, and reports any that is inside itself. */
    fun checkBlocks(report: Report, checkEntry: (E, String) -> Unit) {
        val done = HashSet<String>()
        fun visit(name: String, inside: List<String>) {
            if (name in inside) return report.error("$blocksWhere.$name", "The block \"$name\" is inside itself")
            if (name in done) return
            blocks[name]?.let { names(it).forEach { inner -> visit(inner, inside + name) } }
            done += name
        }
        for ((name, entries) in blocks) {
            check(entries, "$blocksWhere.$name", report, checkEntry)
            visit(name, emptyList())
        }
    }

    private fun names(entries: List<E>): Set<String> = entries.flatMapTo(LinkedHashSet()) { entry ->
        when (val n = node(entry)) {
            is Node.Items -> emptySet()
            is Node.Repeat -> names(n.of)
            is Node.Block -> setOf(n.name)
        }
    }
}

/**
 * The most ends in a warp, or picks in a piece, that are written out. Far more than any real draft: it
 * keeps a damaged file, such as one with a repeat of a billion, from using up the memory.
 */
internal const val MOST_THREADS: Int = 1_000_000

/** One thread of a color order. */
internal data class Strand(val yarns: List<String>, val spacing: Double?)

internal val colorOrders = Bracketed<ColorEntry, Strand>(emptyMap(), "") {
    when (it) {
        is ColorEntry.Threads -> Node.Items(listOf(Strand(it.yarns, it.spacing)), it.count)
        is ColorEntry.Repeat -> Node.Repeat(it.times, it.of)
    }
}

internal val pickupPatterns = Bracketed<PickupEntry, StickSide>(emptyMap(), "") {
    when (it) {
        is PickupEntry.Slots -> Node.Items(it.stick)
        is PickupEntry.Repeat -> Node.Repeat(it.times, it.of)
    }
}

/** Where one end goes. */
internal data class Place(val shafts: List<Int>, val through: List<HeddlePlace>)

internal fun Draft.threadings() = Bracketed<ThreadingEntry, Place>(blocks?.threading.orEmpty(), "blocks.threading") { entry ->
    when (entry) {
        is ThreadingEntry.Ends -> Node.Items(entry.shafts.map { Place(if (it == 0) emptyList() else listOf(it), emptyList()) })
        is ThreadingEntry.MultiShaftEnd -> Node.Items(listOf(Place(entry.shafts, emptyList())))
        is ThreadingEntry.HeddleEnds -> Node.Items(entry.through.map { Place(emptyList(), it) })
        is ThreadingEntry.Block -> Node.Block(entry.name)
        is ThreadingEntry.Repeat -> Node.Repeat(entry.times, entry.of)
    }
}

internal fun Draft.pickLists() = Bracketed<PickEntry, Shedding>(blocks?.weaving.orEmpty(), "blocks.weaving") { entry ->
    when (entry) {
        is PickEntry.Treadles -> Node.Items(entry.picks.map { Shedding.Treadles(it) })
        is PickEntry.Lift -> Node.Items(entry.picks.map { Shedding.Lift(it) })
        is PickEntry.Heddles -> Node.Items(entry.picks.map { Shedding.Heddles(it, entry.pickup) })
        is PickEntry.Block -> Node.Block(entry.name)
        is PickEntry.Repeat -> Node.Repeat(entry.times, entry.of)
    }
}
