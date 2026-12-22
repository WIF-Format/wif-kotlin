package org.wifformat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WifWriterTest {

    /** The 2-2 twill from the guide's appendix, built in code. */
    private val twill = WifDocument(
        header = WifHeader(sourceProgram = "Example", date = "March 3, 1996"),
        weaving = WifWeaving(shafts = 4, treadles = 4, risingShed = true),
        colorTable = WifRows.of(1 to WifColor(0, 0, 128), 2 to WifColor(255, 255, 255)),
        warp = WifThreads(
            settings = WifThreadSettings(threads = 4, color = 1, units = WifUnits.INCHES, spacing = 1.0 / 24),
            colors = WifRows.fromList(listOf(1, 2, 1, 2), omit = 1),
        ),
        weft = WifThreads(settings = WifThreadSettings(threads = 4, color = 2)),
        threading = WifRows.fromList(listOf(listOf(1), listOf(2), listOf(3), listOf(4))),
        tieup = WifRows.fromList(listOf(listOf(1, 2), listOf(2, 3), listOf(3, 4), listOf(1, 4))),
        treadling = WifRows.fromList(listOf(listOf(1), listOf(2), listOf(3), listOf(4))),
    )

    private fun lines(text: String) = text.split("\r\n")

    @Test
    fun writesACompleteFile() {
        val result = WifWriter().write(twill)
        assertEquals(emptyList(), result.diagnostics)
        assertEquals(
            """
            [WIF]
            Version=1.1
            Source Program=Example
            Date=March 3, 1996

            [CONTENTS]
            WEAVING=1
            COLOR PALETTE=1
            COLOR TABLE=1
            WARP=1
            WEFT=1
            THREADING=1
            TIEUP=1
            TREADLING=1
            LIFTPLAN=1
            WARP COLORS=1

            [WEAVING]
            Shafts=4
            Treadles=4
            Rising Shed=1

            [COLOR PALETTE]
            Entries=2
            Range=0,255

            [COLOR TABLE]
            1=0,0,128
            2=255,255,255

            [WARP]
            Threads=4
            Color=1
            Units=Inches
            Spacing=0.041666666666666664

            [WEFT]
            Threads=4
            Color=2

            [THREADING]
            1=1
            2=2
            3=3
            4=4

            [TIEUP]
            1=1,2
            2=2,3
            3=3,4
            4=1,4

            [TREADLING]
            1=1
            2=2
            3=3
            4=4

            [LIFTPLAN]
            1=1,2
            2=2,3
            3=3,4
            4=1,4

            [WARP COLORS]
            2=2
            4=2

            """.trimIndent().replace("\n", "\r\n"),
            result.text,
        )
    }

    @Test
    fun readsBackWhatItWrote() {
        val doc = WifReader().read(WifWriter().write(twill).bytes)
        assertEquals(twill.warpEnds(), doc.warpEnds())
        assertEquals(twill.tieup, doc.tieup)
        assertEquals(listOf(1, 2), doc.weftPicks()[0].liftShafts)
        assertEquals(emptyList(), doc.diagnostics.filter { it.severity != WifDiagnostic.Severity.INFO })
    }

    @Test
    fun lineFeedsOnRequest() {
        val text = WifWriter(lineEnding = "\n").write(twill).text
        assertFalse('\r' in text)
        assertTrue(text.startsWith("[WIF]\nVersion=1.1\n"))
        assertFailsWith<IllegalArgumentException> { WifWriter(lineEnding = "\r") }
    }

    @Test
    fun alwaysWritesRisingShed() {
        val doc = twill.copy(weaving = WifWeaving(shafts = 4, treadles = 4))
        assertTrue("Rising Shed=1" in lines(WifWriter().write(doc).text))
        val sinking = twill.copy(weaving = WifWeaving(shafts = 4, treadles = 4, risingShed = false))
        assertTrue("Rising Shed=0" in lines(WifWriter().write(sinking).text))
    }

    @Test
    fun keepsAGivenLiftPlanAndCanSkipDerivingOne() {
        val withPlan = twill.copy(liftplan = WifRows.of(1 to listOf(4)))
        val text = WifWriter().write(withPlan).text
        assertTrue("[LIFTPLAN]\r\n1=4\r\n" in text)

        val without = WifWriter(deriveLiftplan = false).write(twill).text
        assertFalse("[LIFTPLAN]" in without)
        assertFalse("LIFTPLAN=1" in without)
    }

    @Test
    fun leavesOutWhatTheGuideSaysNotToWrite() {
        val doc = twill.copy(
            header = WifHeader(sourceProgram = "Example", date = "today", developers = "someone@example.com"),
            warp = twill.warp.copy(
                settings = twill.warp.settings!!.copy(units = WifUnits.DECIPOINTS, spacingZoom = 4),
                spacingZoom = WifRows.of(1 to 2),
            ),
        )
        val result = WifWriter().write(doc)
        val text = lines(result.text)
        assertFalse(text.any { it.startsWith("Developers") })
        assertFalse(text.any { "ZOOM" in it.uppercase() })
        assertTrue("Units=Inches" in text)
        val messages = result.diagnostics.map { it.message }
        assertTrue(messages.any { "e-mail" in it })
        assertTrue(messages.any { "Decipoints" in it })
        assertTrue(messages.any { "zoom" in it.lowercase() })
    }

    @Test
    fun writesDevelopersWhenItIsACompanyName() {
        val doc = twill.copy(header = twill.header!!.copy(developers = "Example Looms"))
        assertTrue("Developers=Example Looms" in lines(WifWriter().write(doc).text))
    }

    @Test
    fun reportsMissingRequiredValues() {
        val result = WifWriter().write(WifDocument(threading = WifRows.of(1 to listOf(3))))
        val text = lines(result.text)
        assertTrue("Shafts=3" in text)
        assertTrue("Threads=1" in text)
        val messages = result.diagnostics.map { it.message }
        assertTrue(messages.any { "Source Program" in it })
        assertTrue(messages.any { "Date" in it })
        assertTrue(messages.any { "shaft count" in it })
    }

    @Test
    fun textStaysOnOneLine() {
        val doc = twill.copy(
            text = WifText(title = "Two\nlines; really"),
            notes = WifRows.lines("First\r\nSecond\n\nFourth\n"),
        )
        val result = WifWriter().write(doc)
        val text = lines(result.text)
        assertTrue("Title=Two lines; really" in text)
        assertEquals(listOf("1=First", "2=Second", "3=", "4=Fourth"), text.dropWhile { it != "[NOTES]" }.drop(1).take(4))
        assertTrue(result.diagnostics.any { "Title had line breaks" in it.message })
        assertEquals("Two lines; really", WifReader().read(result.text).text?.title)
    }

    @Test
    fun emptyShaftListsAreWrittenAsZero() {
        val doc = twill.copy(threading = WifRows.of(1 to listOf(1), 2 to emptyList()))
        assertTrue("2=0" in lines(WifWriter().write(doc).text))
    }

    @Test
    fun formatsNumbers() {
        assertEquals("0", WifValues.format(0.0))
        assertEquals("24", WifValues.format(24.0))
        assertEquals("0.04", WifValues.format(0.04))
        assertEquals("-0.5", WifValues.format(-0.5))
        assertEquals("0.0000001", WifValues.format(1e-7))
        assertEquals("1234567.25", WifValues.format(1234567.25))
        for (value in listOf(1.0 / 3, 1.0 / 24, 2.54, 0.1 + 0.2, 123.456)) {
            assertEquals(value, WifValues.format(value).toDouble())
        }
        assertFailsWith<IllegalArgumentException> { WifValues.format(Double.NaN) }
    }

    @Test
    fun builderChecksKeys() {
        assertFailsWith<IllegalArgumentException> { WifSection.build("X") { put("a=b", "c") } }
        assertFailsWith<IllegalArgumentException> { WifSection.build("X") { put("[a", "c") } }
        assertFailsWith<IllegalArgumentException> { WifSection.build("X") { put(";a", "c") } }
        assertFailsWith<IllegalArgumentException> { WifSection.build("X") { row(0, "c") } }
        assertFailsWith<IllegalArgumentException> { WifSection.build("A]B") { } }
        val s = WifSection.build("X") {
            put("Key", "one")
            put("KEY", "two")
            put("Skipped", null as String?)
            row(2, listOf(1, 3))
        }
        assertEquals(listOf("two"), s.lines.filter { it.key.equals("key", true) }.map { it.value })
        assertNull(s.raw("Skipped"))
        assertEquals(listOf(1, 3), s.intListRows()[2])
    }

    @Test
    fun aDocumentCanBeChangedAndRewritten() {
        val read = WifReader().read(WifWriter().write(twill).text)
        val changed = read.copy(text = WifText(title = "Renamed"))
        val again = WifReader().read(WifWriter().write(changed).text)
        assertEquals("Renamed", again.text?.title)
        assertEquals(read.threading, again.threading)
    }
}
