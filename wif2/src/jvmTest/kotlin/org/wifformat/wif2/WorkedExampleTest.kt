package org.wifformat.wif2

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The example that the WIF 2 guide works out by hand. The tables here are the ones in the guide:
 * https://developer.wif-format.org/v2/wif-format_v2_guide.html#a-worked-example
 *
 * The guide shows end 1 on the right, where weavers look for it. In these lists, end 1 comes first, on the left.
 */
class WorkedExampleTest {
    private val draft = Wif2.readDraft(checkNotNull(javaClass.getResource("/examples/worked-example.wif2")).readText())
    private val piece = draft.weft.pieces.single()

    @Test
    fun theEnds() {
        val ends = draft.warpEnds()
        assertEquals("1 2 3 4 1 2 3 4 3 2", ends.joinToString(" ") { it.shafts.single().toString() })
        assertEquals("navy navy navy gold gold navy navy navy gold gold", ends.joinToString(" ") { it.yarns.single() })
    }

    @Test
    fun thePicks() {
        val picks = draft.picks(piece)
        assertEquals("1 2 3 4 1 2 3 4 1 2 3 4", picks.joinToString(" ") { (it.shedding as Shedding.Treadles).treadles.single().toString() })
        assertEquals("white white white white red red red red white white white white", picks.joinToString(" ") { it.yarns.single() })
    }

    @Test
    fun theRaisedEnds() {
        val fourTreadles = listOf(
            "xx..xx...x",
            ".xx..xx.xx",
            "..xx..xxx.",
            "x..xx..x..",
        )
        val raised = draft.raisedEnds(piece).map { pick -> pick.joinToString("") { if (it) "x" else "." } }
        assertEquals(fourTreadles + fourTreadles + fourTreadles, raised)
    }
}
