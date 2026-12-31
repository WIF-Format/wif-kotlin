package org.wifformat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Reads every sample (see [Samples]), writes it, and reads the result again. The draft must come back
 * the same, the second file must read without warnings, and writing it once more must give exactly
 * the same text.
 */
class WifRoundTripCorpusTest {

    @Test
    fun everySampleRoundTrips() {
        val problems = ArrayList<String>()
        for (sample in Samples.all) {
            val original = WifReader().read(sample.bytes)
            val written = WifWriter(keepUnknownSections = true).write(original)
            val again = WifReader().read(written.bytes)
            val name = sample.name

            fun check(what: String, expected: Any?, actual: Any?) {
                if (expected != actual) problems += "$name: $what\n    was     $expected\n    now     $actual"
            }

            check("text", original.text, again.text)
            check("notes", original.notes, again.notes)
            check("shafts", original.weaving?.shafts, again.weaving?.shafts)
            check("rising shed", original.weaving?.risingShed ?: true, again.weaving?.risingShed)
            check("colors", (1..original.colorTable.maxNumber).map(original::rgb), (1..again.colorTable.maxNumber).map(again::rgb))
            check("threading", original.threading, again.threading)
            check("tieup", original.tieup, again.tieup)
            check("treadling", original.treadling, again.treadling)
            if (!original.liftplan.isEmpty()) check("liftplan", original.liftplan, again.liftplan)
            check("warp ends", original.warpEnds(), again.warpEnds())
            if (original.liftplan.isEmpty()) {
                // The writer adds a lift plan worked out from the tie-up and treadling.
                check("weft picks", original.weftPicks(), again.weftPicks().map { it.copy(liftShafts = emptyList()) })
                for (pick in again.weftPicks()) {
                    val lifted = pick.treadles.flatMap { original.tieup[it] ?: emptyList() }.distinct().sorted()
                    if (!original.treadling.isEmpty()) check("derived lift for pick ${pick.number}", lifted, pick.liftShafts)
                }
            } else {
                check("weft picks", original.weftPicks(), again.weftPicks())
            }
            check(
                "private sections",
                original.file.privateSections.map { it.canonicalName to it.lines.map { l -> l.key to l.value } },
                again.file.privateSections.map { it.canonicalName to it.lines.map { l -> l.key to l.value } },
            )
            again.diagnostics.filter { it.severity != WifDiagnostic.Severity.INFO }
                .forEach { problems += "$name: re-read: $it" }
            check("second write", written.text, WifWriter(keepUnknownSections = true).write(again).text)
            val withoutPrivate = WifFile.parse(WifWriter().write(original).text)
            check("private sections by default", emptyList<String>(), withoutPrivate.privateSections.map { it.canonicalName })
        }
        println("WifRoundTripCorpusTest: round-tripped ${Samples.all.size} files")
        problems.forEach(::println)
        assertTrue(Samples.bundled.size >= 14)
        assertEquals(emptyList(), problems)
    }
}
