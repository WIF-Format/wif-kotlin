package org.wifformat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WifReaderTest {

    private val sample = """
        [WIF]
        Version=1.1
        Date=April 20, 1997
        Source Program=Test
        [CONTENTS]
        WEAVING=yes
        THREADING=1
        LIFTPLAN=0
        [TEXT]
        Title=Rose; path
        Author=A. Weaver
        [WEAVING]
        Shafts=4 ; four
        Treadles=4
        Rising Shed=on
        [COLOR PALETTE]
        Entries=2
        Range=0,999
        [COLOR TABLE]
        1=999,999,999
        2=0,0,0
        [WARP]
        Threads=4
        Color=1
        Units=Inches
        Spacing=0.05
        [WEFT]
        Threads=3
        Color=2,10,20,30
        [WARP COLORS]
        3=2,0,0,0
        [THREADING]
        4=4
        1=1
        2=2,0
        [TIEUP]
        1=1,2
        2=2,3
        [TREADLING]
        1=1
        3=2
        [NOTES]
        1=First line; with a semicolon
        2=Second
    """.trimIndent()

    @Test
    fun decodesStandardSections() {
        val doc = WifReader().read(sample)

        assertEquals(WifHeader("1.1", "April 20, 1997", "Test", null), doc.header)
        assertEquals(mapOf("WEAVING" to true, "THREADING" to true, "LIFTPLAN" to false), doc.contents)
        assertEquals("Rose; path", doc.text?.title, "a ';' in a string is literal")
        assertEquals(WifWeaving(4, 4, true), doc.weaving)
        assertEquals(WifColorPalette(2, WifColorRange(0, 999)), doc.colorPalette)
        assertEquals(WifColor(999, 999, 999), doc.colorTable[1])
        assertEquals(WifColor(255, 255, 255), doc.rgb(1))
        assertEquals(WifUnits.INCHES, doc.warp.settings?.units)
        assertEquals(2, doc.weft.settings?.color)
        assertEquals(WifColor(10, 20, 30), doc.weft.settings?.colorRgb)
        assertEquals(2, doc.warp.colors[3], "obsolete trailing RGB ignored")
        assertEquals(listOf(2), doc.threading[2], "shaft 0 dropped")
        assertEquals(listOf(1, 2, 4), doc.threading.numbers)
        assertEquals(listOf(2, 3), doc.tieup[2])
        assertTrue(doc.liftplan.isEmpty())
        assertEquals("First line; with a semicolon", doc.notes[1])
        // The sample's [CONTENTS] is deliberately incomplete, which is only worth a note.
        assertEquals(listOf("CONTENTS"), doc.diagnostics.map { it.section }, doc.diagnostics.joinToString())
        assertEquals(WifDiagnostic.Severity.INFO, doc.diagnostics.single().severity)
    }

    @Test
    fun resolvesSparseRowsAgainstDefaults() {
        val doc = WifReader().read(sample)

        val ends = doc.warpEnds()
        assertEquals(4, ends.size)
        assertEquals(WarpEnd(3, emptyList(), 2, 0.05, null), ends[2])
        assertEquals(listOf(4), ends[3].shafts)
        assertEquals(1, ends[3].color)

        val picks = doc.weftPicks()
        assertEquals(3, picks.size)
        assertEquals(emptyList(), picks[1].treadles)
        assertEquals(listOf(2), picks[2].treadles)
        assertEquals(2, picks[1].color)
    }

    @Test
    fun toleratesMalformedInput() {
        val doc = WifReader().read(
            "junk before\r[weaving]\r\nShafts=lots\nTreadles=6\n\n[WEAVING]\nTreadles=8\n" +
                "[THREADING]\n1=1\n2=x\n[EMPTY]\n[BITMAP FILE] ; suspended\nFile=a.bmp\n",
        )

        assertEquals(WifWeaving(null, 8, null), doc.weaving, "merged duplicate section; last key wins")
        assertEquals(listOf(1), doc.threading.numbers)
        assertNull(doc.header)

        val messages = doc.diagnostics.map { it.message }
        assertTrue(messages.any { "before the first section" in it })
        assertTrue(messages.any { "Shafts" in it })
        assertTrue(messages.any { "more than once" in it })
        assertTrue(messages.any { "Duplicate key" in it })
        assertTrue(messages.any { "Row 2" in it })
        assertTrue(messages.any { "Missing the required [WIF]" in it })
        assertTrue(doc.diagnostics.any { it.section == "BITMAP FILE" && it.severity == WifDiagnostic.Severity.INFO })
    }

    @Test
    fun fallsBackToLatin1() {
        val bytes = "[TEXT]\nTitle=Caf".encodeToByteArray() + byteArrayOf(0xE9.toByte())
        assertEquals("Café", WifReader().read(bytes).text?.title)

        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "[TEXT]\nTitle=Café".encodeToByteArray()
        assertEquals("Café", WifReader().read(bom).text?.title)
    }

    @Test
    fun symbolsAreIgnoredWithANoteAndNeverWritten() {
        val text = "[WIF]\nVersion=1.1\nSource Program=Test\nDate=today\n" +
            "[WARP]\nThreads=2\nSymbol='X'\nSymbol Number=1\n" +
            "[WARP SYMBOL PALETTE]\nEntries=1\n[WARP SYMBOL TABLE]\n1=L\n[WEFT SYMBOLS]\n1=1\n"
        val doc = WifReader().read(text)
        val notes = doc.diagnostics.filter { "Symbols are not supported" in it.message }
        assertEquals(5, notes.size, notes.toString())
        assertTrue(notes.all { it.severity == WifDiagnostic.Severity.INFO })
        assertEquals(2, doc.warp.settings?.threads)
        assertFalse("SYMBOL" in WifWriter().write(doc).text.uppercase())
    }

    @Test
    fun valueGrammar() {
        assertEquals(12, WifValues.int("12 ; comment"))
        assertEquals(4, WifValues.int("4.0"))
        assertNull(WifValues.int("abc"))
        assertEquals(0.05, WifValues.double("0.05"))
        assertEquals(true, WifValues.boolean("YES"))
        assertEquals(false, WifValues.boolean("off"))
        assertNull(WifValues.boolean("maybe"))
        assertEquals(listOf(1, 5), WifValues.intList("1, ,5"))
        assertNull(WifValues.intList("1,x"))
        assertEquals(WifColor(128, 0, 255), WifColor(500, 0, 999).to8Bit(WifColorRange(0, 999)))
    }
}
