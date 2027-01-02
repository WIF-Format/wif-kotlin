package org.wifformat.wif2

import kotlin.test.Test
import kotlin.test.assertEquals

class DraftCheckTest {
    private val a = colors("a")
    private val straight = listOf(ThreadingEntry.Ends(listOf(1, 2, 3, 4)))
    private val twill = treadles(1, 2, 3, 4)

    private fun colors(vararg yarns: String): List<ColorEntry> = yarns.map { ColorEntry.Threads(it) }
    private fun treadles(vararg treadles: Int): List<PickEntry> = listOf(PickEntry.Treadles(treadles.map { listOf(it) }))

    private fun section(picks: List<PickEntry>, colors: List<ColorEntry>, length: Double? = null, times: Int? = null, tabby: Tabby? = null) =
        Section(picks = picks, colorOrder = colors, length = length, times = times, tabby = tabby)

    private fun draft(
        vararg sections: Section,
        threading: List<ThreadingEntry> = straight,
        warpColors: List<ColorEntry> = a,
        loom: Loom = Loom.Shaft(4),
        sett: Double? = null,
        blocks: Blocks? = null,
        pickups: List<PickupStick> = emptyList(),
    ) = Draft(
        loom = loom,
        yarns = listOf(Yarn("a", color = "#112233"), Yarn("b", color = "#ffffff"), Yarn("c")),
        warp = Warp(threading = threading, colorOrder = warpColors),
        weft = Weft(pieces = listOf(Piece(sections = sections.toList())), sett = sett),
        tieup = if (loom is Loom.Shaft) listOf(listOf(1, 2), listOf(2, 3), listOf(3, 4), listOf(1, 4)) else null,
        blocks = blocks,
        pickups = pickups,
    )

    private fun errors(draft: Draft) = draft.diagnostics().filter { it.severity == Wif2Diagnostic.Severity.ERROR }.map { "${it.path}: ${it.message}" }
    private fun heddle(vararg places: HeddlePlace) = ThreadingEntry.HeddleEnds(places.map { listOf(it) })

    @Test
    fun warnsWhenTheListsDoNotComeOutEven() {
        val draft = draft(section(twill, colors("a", "b", "c")))
        assertEquals(listOf("WARNING: The picks (4) and the color order (3) do not come out even (weft.pieces[0].sections[0])"), draft.diagnostics().map { it.toString() })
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
                "weft.pieces[0].sections[0].length: A length needs a sett for the weft, to estimate how many times to weave the picks",
                "weft.pieces[0].sections[0].times: A section with a length must also say about how many times to weave the picks",
            ),
            errors(draft),
        )
    }

    @Test
    fun repeatsCanBeTwoDeepButNoDeeper() {
        fun repeat(vararg of: ThreadingEntry) = ThreadingEntry.Repeat(2, of.toList())
        val ends = straight.single()
        val blocks = Blocks(threading = listOf(Blocks.Threading("A", listOf(repeat(ends)))))
        fun errors(threading: ThreadingEntry) = errors(draft(section(twill, a), threading = listOf(threading), blocks = blocks))
        val tooDeep = "A repeat can have another repeat inside it, but no deeper. The repeats in a block count too"

        assertEquals(emptyList(), errors(repeat(repeat(ends))))
        assertEquals(listOf("warp.threading[0].of[0].of[0]: $tooDeep"), errors(repeat(repeat(repeat(ends)))))
        // The repeat in block A counts too.
        assertEquals(emptyList(), errors(repeat(ThreadingEntry.Block("A"))))
        assertEquals(listOf("warp.threading[0].of[0].of[0]: $tooDeep"), errors(repeat(repeat(ThreadingEntry.Block("A")))))
    }

    @Test
    fun aBlockCannotHaveABlockInIt() {
        val blocks = Blocks(threading = listOf(Blocks.Threading("A", listOf(ThreadingEntry.Block("B"))), Blocks.Threading("B", listOf(ThreadingEntry.Block("A")))))
        val draft = draft(section(twill, a), threading = listOf(ThreadingEntry.Block("A")), blocks = blocks)
        assertEquals(
            listOf("blocks.threading[0].of[0]: A block cannot have another block in it", "blocks.threading[1].of[0]: A block cannot have another block in it"),
            errors(draft),
        )
    }

    @Test
    fun checksStrandsHeldTogether() {
        fun with(vararg strands: String) = draft(section(twill, colors("both"))).let { draft ->
            draft.copy(yarns = draft.yarns + Yarn("ab", strands = listOf("a", "b")) + Yarn("both", color = "#889191", strands = strands.toList()))
        }
        assertEquals(emptyList(), with("a", "b").diagnostics())
        assertEquals(emptyList(), with("a", "a", "c").diagnostics())
        assertEquals(with("a", "b").yarns, Wif2.readDraft(Wif2.write(with("a", "b"))).yarns)
        assertEquals(listOf("yarns[4]: Strands that are held together are at least 2, but it has 1"), errors(with("a")))
        assertEquals(listOf("yarns[4]: Strands that are held together are at least 2, but it has 0"), errors(with()))
        assertEquals(listOf("yarns[4]: There is no yarn \"zebra\""), errors(with("a", "zebra")))
        assertEquals(listOf("yarns[4]: The strand \"ab\" has strands of its own"), errors(with("a", "ab")))

        // A colorway can also give a strand strands of its own.
        fun colorway(vararg yarns: Yarn) = errors(with("a", "b").copy(colorways = listOf(Colorway("Other", yarns.toList()))))
        assertEquals(emptyList(), colorway(Yarn("a", color = "#445566"), Yarn("both", strands = listOf("a", "c"))))
        assertEquals(
            listOf("colorways[0].yarns[0]: The strand \"ab\" has strands of its own"),
            colorway(Yarn("both", strands = listOf("a", "ab"))),
        )
        assertEquals(
            listOf("colorways[0].yarns[0]: It is a strand of another yarn, so it cannot have strands of its own"),
            colorway(Yarn("b", strands = listOf("c", "c")), Yarn("ab")),
        )
    }

    @Test
    fun yarnsStayInOrderAndHaveDifferentIds() {
        val yarns = listOf(Yarn("z"), Yarn("a"), Yarn("m"))
        val draft = draft(section(twill, a)).copy(yarns = yarns)
        assertEquals(yarns, Wif2.readDraft(Wif2.write(draft)).yarns)

        val twice = draft.copy(yarns = yarns + Yarn("a"), colorways = listOf(Colorway("Other", listOf(Yarn("z"), Yarn("z")))))
        assertEquals(
            listOf("yarns[3]: Another yarn has the same id, \"a\"", "colorways[0].yarns[1]: Another yarn has the same id, \"z\""),
            errors(twice),
        )
    }

    @Test
    fun blocksAndSticksHaveDifferentNames() {
        val threading = Blocks.Threading("A", straight)
        val weaving = Blocks.Weaving("A", twill)
        val draft = draft(section(twill, a), blocks = Blocks(listOf(threading), listOf(weaving)))
        assertEquals(emptyList(), draft.diagnostics(), "a threading block and a weaving block can share a name")
        assertEquals(draft.blocks, Wif2.readDraft(Wif2.write(draft)).blocks)

        val stick = PickupStick("P", listOf(PickupEntry.Slots(listOf(StickSide.OVER))))
        assertEquals(
            listOf(
                "pickups[1]: Another pick-up stick has the same name, \"P\"",
                "blocks.threading[1]: Another block has the same name, \"A\"",
                "blocks.weaving[1]: Another block has the same name, \"A\"",
            ),
            errors(draft.copy(blocks = Blocks(listOf(threading, threading), listOf(weaving, weaving)), pickups = listOf(stick, stick))),
        )
    }

    @Test
    fun checksTheSleying() {
        fun draft(sley: List<SleyEntry>, dents: Double = 10.0) = draft(section(twill, a)).let { it.copy(warp = it.warp.copy(reeds = listOf(Reed(dents, sley)))) }
        fun repeat(times: Int, vararg of: SleyEntry) = SleyEntry.Repeat(times, of.toList())
        val one = SleyEntry.Dents(listOf(1))

        val crammedAndSpaced = draft(listOf(SleyEntry.Dents(listOf(2, 2)), repeat(8, one), repeat(3, SleyEntry.Dents(listOf(1, 0, 1)))))
        assertEquals(emptyList(), crammedAndSpaced.diagnostics())
        assertEquals(crammedAndSpaced.warp, Wif2.readDraft(Wif2.write(crammedAndSpaced)).warp)
        assertEquals(18, countSleyed(crammedAndSpaced.warp.reeds[0].sley))

        assertEquals(1, errors(draft(listOf(one), dents = 0.0)).size)
        assertEquals(listOf("warp.reeds[0].sley: The list is empty"), errors(draft(emptyList())))
        assertEquals(listOf("warp.reeds[0].sley: Every dent is empty"), errors(draft(listOf(SleyEntry.Dents(listOf(0, 0))))))
        assertEquals(listOf("warp.reeds[0].sley[0]: A dent cannot have fewer than 0 ends"), errors(draft(listOf(SleyEntry.Dents(listOf(2, -1))))))
        assertEquals(1, errors(draft(listOf(repeat(2, repeat(2, repeat(2, one)))))).size, "no more than two deep")
    }

    @Test
    fun twoYarnsCanHaveTheSameColor() {
        val natural = listOf(Yarn("thin", color = "#F2EAD3", size = "10/2"), Yarn("thick", color = "#F2EAD3", size = "3/2"))
        val draft = draft(section(twill, colors("thin", "thick")), warpColors = colors("thick", "thin")).copy(yarns = natural)
        assertEquals(emptyList(), draft.diagnostics())

        val screen = draft.copy(yarns = listOf(natural[0], natural[1].copy(screenColor = "#8899AA")))
        assertEquals(emptyList(), screen.diagnostics())
        assertEquals(screen.yarns, Wif2.readDraft(Wif2.write(screen)).yarns)
        val wrong = draft.copy(yarns = listOf(natural[0], natural[1].copy(screenColor = "blue")))
        assertEquals(listOf("WARNING: \"blue\" is not a color such as #1F3A6B (yarns[1])"), wrong.diagnostics().map { it.toString() })
    }

    @Test
    fun warnsAboutAMarkerColorThatIsNotAColor() {
        val draft = draft(section(twill, a), threading = straight + ThreadingEntry.Marker(color = "red"))
        assertEquals(listOf("WARNING: \"red\" is not a color such as #1F3A6B (warp.threading[1])"), draft.diagnostics().map { it.toString() })
    }

    @Test
    fun aRepeatOrCountIsAtMost10000() {
        fun errors(times: Int, count: Int) =
            errors(draft(section(twill, listOf(ColorEntry.Repeat(times, a), ColorEntry.Threads("a", count)))))
        assertEquals(emptyList(), errors(10_000, 10_000))
        for (bad in listOf(0, -1, 10_001, Int.MAX_VALUE)) assertEquals(2, errors(bad, bad).size, "$bad")
    }

    @Test
    fun aHugeDraftIsAnErrorAndNotACrash() {
        fun ends(outer: Int, inner: Int) =
            draft(section(twill, a), threading = listOf(ThreadingEntry.Repeat(outer, listOf(ThreadingEntry.Repeat(inner, straight)))))
        assertEquals(emptyList(), errors(ends(250, 100)))
        assertEquals(listOf("warp: There are more than 100,000 ends or picks"), errors(ends(251, 100)))
        assertEquals(1, errors(ends(10_000, 10_000)).size)
        assertEquals(listOf("warp: There are more than 100,000 ends or picks"), errors(draft(section(twill, a), warpColors = listOf(ColorEntry.Repeat(10_000, colors("a", "b", "c", "a", "b", "c", "a", "b", "c", "a", "b"))))))

        val fourHundred = listOf(PickEntry.Repeat(100, twill))
        fun picks(vararg times: Int) = draft(*times.map { section(fourHundred, a, times = it) }.toTypedArray())
        assertEquals(emptyList(), errors(picks(125, 125)))
        assertEquals(listOf("weft.pieces[0]: There are more than 100,000 ends or picks"), errors(picks(125, 126)))
        assertEquals(1, errors(picks(10_000)).size)
    }

    @Test
    fun markersAndFloatingSelvedgesAreKept() {
        val edge = ThreadingEntry.FloatingSelvedge("b")
        val marked = draft(
            section(twill + PickEntry.Marker("center", "#ff0000") + twill, a),
            threading = listOf(edge) + straight + ThreadingEntry.Marker(color = "#00ff00") + straight + edge,
        )
        assertEquals(emptyList(), marked.diagnostics())
        val saved = Wif2.readDraft(Wif2.write(marked))
        assertEquals(marked.warp, saved.warp)
        assertEquals(marked.weft, saved.weft)
    }

    @Test
    fun aFloatingSelvedgeIsOnlyAtTheEdge() {
        val edge = ThreadingEntry.FloatingSelvedge("a")
        val message = "A floating selvedge must be the first or the last entry of the warp's threading"
        fun errors(vararg threading: ThreadingEntry) = errors(draft(section(twill, a), threading = threading.toList()))
        assertEquals(emptyList(), errors(edge, straight[0]))
        assertEquals(listOf("warp.threading[1]: $message"), errors(straight[0], edge, straight[0]))
        assertEquals(listOf("warp.threading[0].of[0]: $message"), errors(ThreadingEntry.Repeat(2, listOf(edge, straight[0]))))
        assertEquals(listOf("warp.threading[0]: There is no yarn \"zebra\""), errors(ThreadingEntry.FloatingSelvedge("zebra"), straight[0]))
        assertEquals(listOf("warp.threading[0]: Shaft 0 is not on the loom, which has 4"), errors(ThreadingEntry.Ends(listOf(0, 1))))
    }

    @Test
    fun warnsAboutATreadleThatIsNotTied() {
        val tieup = listOf(listOf(1, 2), emptyList(), listOf(3, 4))
        val skipped = draft(section(treadles(1, 3), a)).copy(tieup = tieup)
        assertEquals(emptyList(), skipped.diagnostics())
        val pressed = draft(section(treadles(1, 2), a)).copy(tieup = tieup)
        assertEquals(
            listOf("WARNING: Treadle 2 is pressed, but it is not tied to any shaft (weft.pieces[0].sections[0].picks[0])"),
            pressed.diagnostics().map { it.toString() },
        )
    }

    @Test
    fun theSpaceBetweenPiecesCannotBeLessThanZero() {
        val draft = draft(section(twill, a))
        fun spaced(space: Double) = draft.copy(weft = draft.weft.copy(spaceBetween = space))
        assertEquals(emptyList(), spaced(2.0).diagnostics())
        assertEquals(2.0, Wif2.readDraft(Wif2.write(spaced(2.0))).weft.spaceBetween)
        assertEquals(listOf("weft.spaceBetween: It is -0.5; it cannot be less than 0"), errors(spaced(-0.5)))
    }

    @Test
    fun markersAloneAreNotADraft() {
        val marker = listOf(PickEntry.Marker())
        assertEquals(listOf("warp.threading: There are no ends on the shafts or heddles"), errors(draft(section(twill, a), threading = listOf(ThreadingEntry.Marker()))))
        assertEquals(listOf("weft.pieces[0].sections[0].picks: There are no picks"), errors(draft(section(marker, a))))
        assertEquals(listOf("weft.pieces[0].sections[0].tabby.picks: There are no picks"), errors(draft(section(twill, a, tabby = Tabby(marker, a)))))
    }

    @Test
    fun checksTheSettOfASection() {
        val hem = section(twill, a, length = 2.0, times = 6, tabby = Tabby(twill, a)).copy(sett = 24.0)
        assertEquals(emptyList(), draft(hem).diagnostics())
        assertEquals(listOf("weft.pieces[0].sections[0].sett: It is -0.5; it must be more than 0"), errors(draft(hem.copy(sett = -0.5))))
    }

    @Test
    fun withTimesTheColorsDoNotHaveToComeOutEven() {
        assertEquals(emptyList(), draft(section(twill, colors("a", "b", "c"), times = 5)).diagnostics())
    }

    @Test
    fun timesIsFrom1To10000() {
        for (times in listOf(0, -1, 10_001)) {
            assertEquals(listOf("weft.pieces[0].sections[0].times: It is $times; it must be from 1 to 10,000"), errors(draft(section(twill, a, times = times))))
        }
    }

    @Test
    fun checksARigidHeddleDraft() {
        fun draft(vararg positions: HeddlePosition) = draft(
            section(listOf(PickEntry.Heddles(listOf(positions.toList()), "P")), a),
            loom = Loom.RigidHeddle(),
            threading = listOf(ThreadingEntry.Repeat(3, listOf(heddle(HeddlePlace.SLOT, HeddlePlace.HOLE)))),
            pickups = listOf(PickupStick("P", listOf(PickupEntry.Slots(listOf(StickSide.OVER, StickSide.UNDER))))),
        )
        assertEquals(emptyList(), draft(HeddlePosition.UP).diagnostics())
        assertEquals(1, errors(draft(HeddlePosition.UP, HeddlePosition.DOWN)).size)
    }
}
