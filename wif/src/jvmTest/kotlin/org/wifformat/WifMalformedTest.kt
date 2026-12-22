package org.wifformat

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Checks how each badly formed file in `src/jvmTest/resources/malformed` is read and written. Each
 * `name.wif` has two expected results next to it:
 *
 * - `name.expected.json`: what the file means once read, and every diagnostic ([WifDump]);
 * - `name.written.wif`: exactly what [WifWriter] writes from it.
 *
 * After a deliberate change, regenerate them with `./gradlew :wif:jvmTest -Pwif.updateExpected`, then
 * review the differences before committing. The folder's README says what each file tests and why
 * the expected result is the right one.
 */
class WifMalformedTest {

    private val dir = File(checkNotNull(System.getProperty("wif.malformed")) { "wif.malformed is not set" })
    private val update = System.getProperty("wif.updateExpected") != null

    private val cases: List<File> = dir.listFiles { f -> f.name.endsWith(".wif") && !f.name.endsWith(".written.wif") }
        .orEmpty().sortedBy { it.name }

    @Test
    fun everyCaseMatchesItsExpectedResults() {
        assertTrue(cases.size >= 15, "found ${cases.size} cases in $dir")
        val mismatches = ArrayList<String>()
        for (case in cases) {
            val doc = WifReader().read(case.readBytes())
            val written = WifWriter().write(doc)
            val json = WifDump.json(doc, written)
            val base = case.name.removeSuffix(".wif")
            val expectedJson = File(dir, "$base.expected.json")
            val expectedWif = File(dir, "$base.written.wif")
            if (update) {
                expectedJson.writeText(json)
                expectedWif.writeBytes(written.bytes)
                continue
            }
            if (!expectedJson.exists() || expectedJson.readText() != json) mismatches += expectedJson.name
            if (!expectedWif.exists() || !expectedWif.readBytes().contentEquals(written.bytes)) mismatches += expectedWif.name
        }
        if (mismatches.isNotEmpty()) {
            fail("Results changed for: $mismatches. If the change is intended, run with -Pwif.updateExpected and review the diff.")
        }
    }

    /** The written files are clean WIF: writing one again changes nothing. */
    @Test
    fun writtenFilesAreStable() {
        for (case in cases) {
            val written = WifWriter().write(WifReader().read(case.readBytes()))
            assertEquals(written.text, WifWriter().write(WifReader().read(written.bytes)).text, case.name)
        }
    }
}
