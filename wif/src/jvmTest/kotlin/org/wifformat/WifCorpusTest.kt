package org.wifformat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Reads every sample draft (see [Samples]) and checks it decodes cleanly. */
class WifCorpusTest {

    @Test
    fun everySampleDecodesCleanly() {
        val problems = ArrayList<String>()
        for (sample in Samples.all) {
            val doc = WifReader().read(sample.bytes)
            val name = sample.name
            if (doc.weaving?.shafts == null) problems += "$name: no shafts"
            val ends = doc.warpEnds()
            val picks = doc.weftPicks()
            if (ends.isEmpty() || picks.isEmpty()) problems += "$name: ${ends.size} ends, ${picks.size} picks"
            if (doc.threading.isEmpty()) problems += "$name: no threading"
            if (doc.treadling.isEmpty() && doc.liftplan.isEmpty()) problems += "$name: no treadling or lift plan"
            // Duplicate keys are real defects in some samples (swpolychrome.wif) and are reported correctly.
            doc.diagnostics
                .filter { it.severity != WifDiagnostic.Severity.INFO && !it.message.startsWith("Duplicate key") }
                .forEach { problems += "$name: $it" }
        }
        println("WifCorpusTest: read ${Samples.all.size} files")
        problems.forEach(::println)
        assertTrue(Samples.bundled.size >= 14)
        assertEquals(emptyList(), problems)
    }

    @Test
    fun theHandWrittenEdgeCasesReadAsExpected() {
        val doc = WifReader().read(Samples.bundled.single { it.name == "edge-cases.wif" }.bytes)
        assertEquals("Tissage d'été ; the semicolon is text", doc.text?.title)
        assertEquals(false, doc.weaving?.risingShed)
        assertEquals(null, doc.header?.developers)
        assertEquals(WifUnits.DECIPOINTS, doc.warp.settings?.units)
        assertEquals(2, doc.warp.colors[3])
        assertEquals(WifColor(255, 0, 0), doc.rgb(1))
        // Symbols are not supported: the keyline and the three warp symbol sections each get a note.
        assertEquals(4, doc.diagnostics.count { "Symbols are not supported" in it.message })
        assertEquals(listOf(2, 3), doc.treadling[2])
        assertEquals(emptyList(), doc.treadling[3])
    }
}
