package org.wifformat.wif2

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ThreadsTest {
    private val a = colors("a")
    private val straight = listOf(ThreadingEntry.Ends(listOf(1, 2, 3, 4)))
    private val twill = treadles(1, 2, 3, 4)

    private fun colors(vararg yarns: String): List<ColorEntry> = yarns.map { ColorEntry.Threads(listOf(it)) }
    private fun treadles(vararg treadles: Int): List<PickEntry> = listOf(PickEntry.Treadles(treadles.map { listOf(it) }))

    private fun section(picks: List<PickEntry>, colors: List<ColorEntry>, length: Double? = null, tabby: Tabby? = null) =
        Section(picks = picks, colorOrder = colors, length = length, tabby = tabby)

    private fun draft(
        vararg sections: Section,
        threading: List<ThreadingEntry> = straight,
        warpColors: List<ColorEntry> = a,
        loom: Loom = Loom.Shaft(4),
        sett: Double? = null,
        blocks: Blocks? = null,
        pickups: Map<String, List<PickupEntry>> = emptyMap(),
    ) = Draft(
        loom = loom,
        yarns = mapOf("a" to Yarn(color = "#112233"), "b" to Yarn(color = "#ffffff"), "c" to Yarn()),
        warp = Warp(threading = threading, colorOrder = warpColors),
        weft = Weft(pieces = listOf(Piece(sections = sections.toList())), sett = sett),
        tieup = if (loom is Loom.Shaft) listOf(listOf(1, 2), listOf(2, 3), listOf(3, 4), listOf(1, 4)) else null,
        blocks = blocks,
        pickups = pickups,
    )

    private fun Draft.picks() = picks(weft.pieces[0])
    private fun List<Pick>.colors() = joinToString("") { it.yarns.joinToString("+") }
    private fun List<Pick>.treadles() = joinToString("") { (it.shedding as Shedding.Treadles).treadles.joinToString("+") }
    private fun BooleanArray.show() = joinToString("") { if (it) "x" else "." }
    private fun Draft.sheds() = raisedEnds(weft.pieces[0]).map { it.show() }
    private fun errors(draft: Draft) = draft.diagnostics().filter { it.severity == Wif2Diagnostic.Severity.ERROR }.map { "${it.path}: ${it.message}" }

    @Test
    fun writesOutRepeatsInsideRepeatsAndBlocks() {
        val ends = draft(
            section(twill, a),
            threading = listOf(
                ThreadingEntry.Repeat(2, listOf(ThreadingEntry.Block("A"), ThreadingEntry.Repeat(2, listOf(ThreadingEntry.Ends(listOf(4)))))),
                ThreadingEntry.MultiShaftEnd(listOf(1, 3)),
                ThreadingEntry.Ends(listOf(0)),
            ),
            blocks = Blocks(threading = mapOf("A" to listOf(ThreadingEntry.Ends(listOf(1, 2))))),
        ).warpEnds()
        assertEquals(listOf(listOf(1), listOf(2), listOf(4), listOf(4), listOf(1), listOf(2), listOf(4), listOf(4), listOf(1, 3), emptyList()), ends.map { it.shafts })
    }

    @Test
    fun theShorterListStartsOver() {
        val ends = draft(section(twill, a), warpColors = colors("a", "b")).warpEnds()
        assertEquals("abab", ends.joinToString("") { it.yarns.single() })
        val picks = draft(section(treadles(1, 2), colors("a", "b", "c", "a"))).picks()
        assertEquals("1212", picks.treadles())
        assertEquals("abca", picks.colors())
    }

    @Test
    fun warnsWhenTheListsDoNotComeOutEven() {
        val draft = draft(section(twill, colors("a", "b", "c")))
        assertEquals(listOf("WARNING: The picks (4) and the color order (3) do not come out even (weft.pieces[0].sections[0])"), draft.diagnostics().map { it.toString() })
        assertEquals("abca", draft.picks().colors())
    }

    @Test
    fun aLengthEndsWithAFullRepeat() {
        fun count(length: Double, sett: Double) = draft(section(twill, colors("a", "b", "c"), length = length), sett = sett).also { assertEquals(emptyList(), it.diagnostics()) }.picks().size
        assertEquals(20, count(2.0, 10.0))
        assertEquals(24, count(2.2, 10.0), "5.5 repeats round up")
        assertEquals(20, count(2.1, 10.0))
        assertEquals(4, count(0.1, 10.0), "never less than one repeat")
        assertEquals(8, count(0.6, 9.999999999999998), "1.5 repeats, but for a rounding error")
    }

    @Test
    fun eachSectionStartsAgain() {
        val picks = draft(section(treadles(1, 2), colors("a", "b"), length = 0.7), section(treadles(3), a), sett = 10.0).picks()
        assertEquals("ababababa", picks.colors())
        assertEquals("121212123", picks.treadles())
        assertEquals(listOf(0, 1), picks.map { it.section }.distinct())
    }

    @Test
    fun tabbyPicksTakeTurns() {
        val section = section(treadles(1, 2, 3), a, tabby = Tabby(treadles(4, 3), colors("b")))
        val after = draft(section).picks()
        assertEquals("142334", after.treadles())
        assertEquals("ababab", after.colors())
        assertEquals(listOf(false, true, false, true, false, true), after.map { it.isTabby })
        assertEquals("413243", draft(section.copy(tabby = section.tabby!!.copy(first = true))).picks().treadles())
        assertEquals(12, draft(section.copy(length = 1.0), sett = 12.0).picks().size, "tabby counts toward the length")
    }

    @Test
    fun aRisingShedRaisesTheTiedShaftsAndASinkingShedTheOthers() {
        assertEquals(listOf("xx..", ".xx.", "..xx", "x..x"), draft(section(twill, a)).sheds())
        assertEquals(listOf("..xx"), draft(section(treadles(1), a), loom = Loom.Shaft(4, shed = Shed.SINKING)).sheds())
        assertEquals(listOf("x.x.", "...."), draft(section(listOf(PickEntry.Lift(listOf(listOf(1, 3), emptyList()))), a)).sheds())
    }

    private fun heddle(vararg places: HeddlePlace) = ThreadingEntry.HeddleEnds(places.map { listOf(it) })

    @Test
    fun aRigidHeddleRaisesHolesAndLowersThem() {
        val up = listOf(HeddlePosition.UP)
        val down = listOf(HeddlePosition.DOWN)
        val neutral = listOf(HeddlePosition.NEUTRAL)
        val draft = draft(
            section(listOf(PickEntry.Heddles(listOf(up, down, neutral)), PickEntry.Heddles(listOf(neutral, up), "P")), a),
            loom = Loom.RigidHeddle(),
            threading = listOf(ThreadingEntry.Repeat(3, listOf(heddle(HeddlePlace.SLOT, HeddlePlace.HOLE)))),
            pickups = mapOf("P" to listOf(PickupEntry.Slots(listOf(StickSide.OVER, StickSide.UNDER)))),
        )
        assertEquals(emptyList(), draft.diagnostics())
        assertEquals(listOf(".x.x.x", "x.x.x.", "......", "x...x.", "xx.xxx"), draft.sheds())
    }

    @Test
    fun withTwoHeddlesOnlyTheRaisedOneCounts() {
        val (hole, slot) = HeddlePlace.HOLE to HeddlePlace.SLOT
        val (up, down) = HeddlePosition.UP to HeddlePosition.DOWN
        val draft = draft(
            section(listOf(PickEntry.Heddles(listOf(listOf(up, down), listOf(down, down), listOf(up, up)))), a),
            loom = Loom.RigidHeddle(2),
            threading = listOf(ThreadingEntry.HeddleEnds(listOf(listOf(hole, slot), listOf(slot, hole), listOf(slot, slot)))),
        )
        assertEquals(listOf("x..", "..x", "xx."), draft.sheds())
    }

    @Test
    fun saysWhatIsWrongAndWhere() {
        val section = section(listOf(PickEntry.Repeat(2, listOf(PickEntry.Treadles(listOf(listOf(7)))))), colors("zebra"), length = 3.0)
        val draft = draft(section, threading = listOf(ThreadingEntry.Ends(listOf(1, 5)), ThreadingEntry.Block("Q"), heddle(HeddlePlace.HOLE)))
        assertEquals(
            listOf(
                "warp.threading[0]: Shaft 5 is not on the loom, which has 4",
                "warp.threading[1]: There is no block \"Q\" in blocks.threading",
                "warp.threading[2]: This entry is for a rigid-heddle loom",
                "weft.pieces[0].sections[0].picks[0].of[0]: Treadle 7 is not in the tie-up, which has 4",
                "weft.pieces[0].sections[0].colorOrder[0]: There is no yarn \"zebra\"",
                "weft.pieces[0].sections[0].length: A length needs a sett for the weft, to work out how many picks it is",
            ),
            errors(draft),
        )
        assertFailsWith<Wif2Exception> { draft.warpEnds() }
        assertFailsWith<Wif2Exception> { draft.picks() }
    }

    @Test
    fun aBlockInsideItselfIsAnErrorAndNotACrash() {
        val loop = Blocks(threading = mapOf("A" to listOf(ThreadingEntry.Block("B")), "B" to listOf(ThreadingEntry.Block("A"))))
        val draft = draft(section(twill, a), threading = listOf(ThreadingEntry.Block("A")), blocks = loop)
        assertEquals(true, errors(draft).any { "inside itself" in it })
        assertFailsWith<Wif2Exception> { draft.warpEnds() }
    }

    @Test
    fun aHugeDraftIsAnErrorAndNotACrash() {
        fun huge(threading: List<ThreadingEntry>, blocks: Blocks? = null) =
            assertFailsWith<Wif2Exception> { draft(section(twill, a), threading = threading, blocks = blocks).warpEnds() }
        val billion = 1_000_000_000
        huge(listOf(ThreadingEntry.Repeat(billion, listOf(ThreadingEntry.Repeat(billion, listOf(ThreadingEntry.Repeat(billion, straight)))))))
        // Each block is the one before it, twice.
        val doubling = (1..80).associate { "b$it" to List(2) { _ -> ThreadingEntry.Block("b${it - 1}") } } + ("b0" to straight)
        huge(listOf(ThreadingEntry.Block("b80")), Blocks(threading = doubling))
        assertFailsWith<Wif2Exception> { draft(section(twill, a, length = 1e300), sett = 10.0).picks() }
        assertFailsWith<Wif2Exception> { draft(section(twill, listOf(ColorEntry.Threads(listOf("a"), count = Int.MAX_VALUE)))).picks() }
        assertFailsWith<Wif2Exception> { draft(section(twill, listOf(ColorEntry.Threads(listOf("a"), count = 0)))).picks() }
    }

    @Test
    fun picksWithTheSameShedShareIt() {
        val raised = draft(section(treadles(1, 2, 1), a)).let { it.raisedEnds(it.weft.pieces[0]) }
        assertContentEquals(raised[0], raised[2])
        assertEquals(true, raised[0] === raised[2])
    }
}
