package org.wifformat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Shows how an application reads and writes its own private sections, for a made-up program "MYAPP". */
class WifExtensionTest {

    data class Yarn(val color: WifColor, val name: String?, val type: String?)

    /** `[PRIVATE MYAPP YARNS]` rows: `R,G,B,name,type,...`. */
    object Yarns : WifPrivateSection<List<Yarn>>("MYAPP", "YARNS") {
        override fun decode(section: WifSection, document: WifDocument): List<Yarn> =
            section.rows { row ->
                val f = WifValues.fields(row)
                if (f.size < 3) return@rows null
                fun text(i: Int) = f.getOrNull(i)?.takeUnless { it.isEmpty() || it.equals("none", true) }
                Yarn(WifColor(f[0].toInt(), f[1].toInt(), f[2].toInt()), text(3), text(4))
            }.toList(default = Yarn(WifColor(0, 0, 0), null, null))

        override fun encode(value: List<Yarn>, section: WifSectionBuilder, document: WifDocument) {
            value.forEachIndexed { i, y ->
                section.row(i + 1, listOf(y.color.r, y.color.g, y.color.b, y.name ?: "none", y.type ?: "none").joinToString(","))
            }
        }
    }

    /** Adds a keyline to the standard `[WEAVING]` section. */
    object LoomName : WifExtension<String> {
        override fun decode(document: WifDocument): String? = document.file.section("WEAVING")?.string("MyApp Loom")
        override fun encode(value: String, document: WifDocument): List<WifSection> =
            listOf(WifSection.build("WEAVING") { put("MyApp Loom", value); put("Shafts", 99) })
    }

    object BrokenWriter : WifPrivateSection<String>("PIXELOOM", "") {
        override fun decode(section: WifSection, document: WifDocument): String? = section.string("Version")
        override fun encode(value: String, section: WifSectionBuilder, document: WifDocument): Unit = error("boom")
    }

    /** `[PRIVATE MYAPP STYLE] Style=`, built with the lambda form. */
    val weaveType = WifPrivateSection.of("MYAPP", "STYLE") { section, _ -> section.string("Style") }

    /** An extension over several sections that also uses the decoded standard data. */
    object ColorCount : WifExtension<Int> {
        override fun decode(document: WifDocument): Int? =
            document.warpEnds().mapNotNull { it.color }.toSet().size.takeIf { it > 0 }
    }

    object Broken : WifPrivateSection<Int>("MYAPP", "STYLE") {
        override fun decode(section: WifSection, document: WifDocument): Int = error("boom")
    }

    private val text = """
        [WIF]
        Version=1.1
        [WARP]
        Threads=2
        Color=1
        [WARP COLORS]
        2=2
        [COLOR TABLE]
        1=0,0,0
        2=255,255,255
        [PRIVATE MYAPP YARNS]
        2=10,20,30,Wool;soft,none,1,0
        1=1,2,3,Cotton,8/2
        [private  myapp   style]
        Style=plain
        [PRIVATE PIXELOOM]
        Version=1.10
    """.trimIndent()

    @Test
    fun decodesRegisteredPrivateSections() {
        val doc = WifReader(listOf(Yarns, weaveType, ColorCount)).read(text)

        assertEquals(
            listOf(Yarn(WifColor(1, 2, 3), "Cotton", "8/2"), Yarn(WifColor(10, 20, 30), "Wool;soft", null)),
            doc[Yarns],
        )
        assertEquals("plain", doc[weaveType])
        assertEquals(2, doc[ColorCount])
        assertEquals(listOf("PRIVATE PIXELOOM"), doc.unclaimedPrivateSections.map { it.canonicalName })
        assertTrue(doc.diagnostics.isEmpty(), doc.diagnostics.joinToString())
    }

    @Test
    fun unregisteredOrAbsentExtensionsAreNull() {
        val doc = WifReader().with(Yarns).read("[WIF]\nVersion=1.1\n[PRIVATE MYAPP YARNS]\n")
        assertNull(doc[Yarns], "empty section")
        assertNull(doc[weaveType], "not registered")
    }

    @Test
    fun failingExtensionBecomesADiagnostic() {
        val doc = WifReader(listOf(Broken, weaveType)).read(text)
        assertNull(doc[Broken])
        assertEquals("plain", doc[weaveType], "later extensions still run")
        val error = doc.diagnostics.single()
        assertEquals(WifDiagnostic.Severity.ERROR, error.severity)
        assertEquals("PRIVATE MYAPP STYLE", error.section)
    }

    @Test
    fun privateSectionNames() {
        val file = WifFile.parse(text)
        val pixeloom = file.privateSections("pixeloom").single()
        assertEquals("PIXELOOM", pixeloom.sourceId)
        assertEquals("", pixeloom.privateName)
        assertEquals("STYLE", file.privateSection("myapp", "style")?.privateName)
    }

    private fun reread(doc: WifDocument, vararg extensions: WifExtension<*>): WifDocument =
        WifReader(extensions.toList()).read(WifWriter().write(doc).text)

    @Test
    fun otherProgramsSectionsAreLeftOut() {
        val result = WifWriter().write(WifReader(listOf(Yarns)).read(text + "\n[LOOM NOTES]\nColor=red"))
        val again = WifFile.parse(result.text)
        assertEquals(listOf("PRIVATE MYAPP YARNS", "PRIVATE MYAPP STYLE"), again.privateSections.map { it.canonicalName })
        assertNull(again.section("LOOM NOTES"))
        assertFalse("PIXELOOM" in result.text, "not listed in [CONTENTS] either")
        assertEquals(
            listOf("PRIVATE PIXELOOM", "LOOM NOTES"),
            result.diagnostics.filter { "not written" in it.message }.map { it.section },
        )
    }

    @Test
    fun withoutExtensionsEveryPrivateSectionIsAnotherPrograms() {
        assertFalse("PRIVATE" in WifWriter().write(WifReader().read(text)).text)
    }

    @Test
    fun aSectionThatCouldNotBeReadIsKept() {
        val doc = WifReader(listOf(Broken)).read(text)
        assertNull(doc[Broken])
        val again = WifFile.parse(WifWriter().write(doc.copy(text = WifText(title = "Changed"))).text)
        assertEquals("plain", again.privateSection("MYAPP", "STYLE")?.string("Style"))
    }

    @Test
    fun otherProgramsSectionsCanBeKept() {
        val again = WifReader().read(WifWriter(keepUnknownSections = true).write(WifReader().read(text)).text)
        assertEquals(
            listOf("PRIVATE MYAPP YARNS", "PRIVATE MYAPP STYLE", "PRIVATE PIXELOOM"),
            again.file.privateSections.map { it.canonicalName },
        )
        assertEquals("10,20,30,Wool;soft,none,1,0", again.file.section("PRIVATE MYAPP YARNS")?.rows?.get(2))
        assertTrue(again.contents.getValue("PRIVATE PIXELOOM"))
    }

    /** Other readers would take such a line as the start of a new section. */
    @Test
    fun aKeptLineThatStartsWithABracketIsNotWritten() {
        val doc = WifReader().read("[WIF]\nVersion=1.1\n[PRIVATE OTHERAPP NOTES]\n1=first\n[unclosed note\n2=last")
        val result = WifWriter(keepUnknownSections = true).write(doc)
        assertTrue("[PRIVATE OTHERAPP NOTES]\r\n1=first\r\n2=last\r\n" in result.text)
        assertTrue(result.diagnostics.any { "starts with '['" in it.message })
    }

    @Test
    fun aReadOnlyExtensionKeepsItsSectionAsRead() {
        val doc = WifReader(listOf(weaveType)).read(text)
        val changed = doc.with(weaveType, "twill")
        assertEquals("plain", reread(changed, weaveType)[weaveType])
    }

    @Test
    fun aWritableExtensionReplacesItsSection() {
        val doc = WifReader(listOf(Yarns)).read(text)
        val yarns = doc[Yarns]!! + Yarn(WifColor(4, 5, 6), "Silk", null)
        val again = reread(doc.with(Yarns, yarns), Yarns)
        assertEquals(yarns, again[Yarns])
        assertEquals("1,2,3,Cotton,8/2", again.file.section("PRIVATE MYAPP YARNS")?.rows?.get(1))
    }

    @Test
    fun anExtensionCanBeWrittenIntoANewDocument() {
        val doc = WifDocument(header = WifHeader(sourceProgram = "Test", date = "today"))
            .with(Yarns, listOf(Yarn(WifColor(7, 8, 9), "Linen", null)))
            .with(weaveType, "ignored, read-only")
        val written = WifWriter().write(doc)
        assertTrue("[PRIVATE MYAPP YARNS]\r\n1=7,8,9,Linen,none\r\n" in written.text)
        assertTrue("PRIVATE MYAPP YARNS=1" in written.text)
        assertFalse("STYLE" in written.text)
    }

    @Test
    fun removingAValueWithAnEmptySectionDropsIt() {
        val doc = WifReader(listOf(Yarns)).read(text)
        assertFalse("MYAPP YARNS" in WifWriter().write(doc.with(Yarns, emptyList())).text)
    }

    @Test
    fun anExtensionCanAddKeylinesToAStandardSection() {
        val doc = WifDocument(
            header = WifHeader(sourceProgram = "Test", date = "today"),
            weaving = WifWeaving(shafts = 4, treadles = 6),
        ).with(LoomName, "Big Loom")
        val result = WifWriter().write(doc)
        val again = WifReader(listOf(LoomName)).read(result.text)
        assertEquals("Big Loom", again[LoomName])
        assertEquals(4, again.weaving?.shafts, "a standard keyline cannot be overwritten")
        assertTrue(result.diagnostics.any { "Shafts" in it.message })
    }

    @Test
    fun aFailingEncoderKeepsTheSectionAsRead() {
        val doc = WifReader(listOf(BrokenWriter)).read(text)
        val result = WifWriter().write(doc)
        assertTrue("[PRIVATE PIXELOOM]\r\nVersion=1.10\r\n" in result.text)
        assertEquals(WifDiagnostic.Severity.ERROR, result.diagnostics.single { it.severity == WifDiagnostic.Severity.ERROR }.severity)
    }
}
