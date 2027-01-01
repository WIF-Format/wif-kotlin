package org.wifformat.wif2

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** The example files of the WIF 2 guide: see the README in the folder. */
class ExamplesTest {
    private val files = File(checkNotNull(javaClass.getResource("/examples")).toURI()).listFiles()!!

    /** Fails if a field of the format is missing from the model, because it would be lost here. */
    @Test
    fun nothingIsLostOrChanged() {
        val drafts = files.filter { it.extension == "wif2" }
        assertEquals(6, drafts.size)
        for (file in drafts) same(file, Wif2.write(Wif2.readDraft(file.readText())))
    }

    @Test
    fun theyHaveNoMistakes() {
        for (file in files.filter { it.extension == "wif2" }) {
            val draft = Wif2.readDraft(file.readText())
            assertEquals(emptyList(), draft.diagnostics(), file.name)
            for (piece in draft.weft.pieces) assertEquals(draft.picks(piece).size, draft.raisedEnds(piece).size, file.name)
        }
    }

    private fun same(file: File, written: String) {
        // The writer leaves out a count of 1. It always says what the units, the shed and the weave type are.
        var text = file.readText().replace(", \"count\": 1 }", " }")
        if ("\"shed\"" !in text) text = text.replace("\"type\": \"shaft\"", "\"type\": \"shaft\", \"shed\": \"rising\"")
        val original = Json.parseToJsonElement(text) as JsonObject
        val always = mapOf("units" to JsonPrimitive("inch"), "weaveType" to JsonPrimitive("balanced"))
        assertEquals(JsonObject(always + original).sameNumbers(), Json.parseToJsonElement(written).sameNumbers(), file.name)
    }
}
