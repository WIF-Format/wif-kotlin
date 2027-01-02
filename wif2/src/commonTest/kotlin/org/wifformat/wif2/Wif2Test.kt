package org.wifformat.wif2

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class Wif2Test {
    private val text = """
        {
          "wif": "2.0",
          "title": "Caf\u00e9 \"twill\"",
          "loom": { "type": "shaft", "shafts": 4, "shed": "rising" },
          "yarns": [ { "id": "navy", "color": "#1F3A6B", "yardsPerPound": 3360, "wrapsPerInch": 20.5 } ],
          "warp": {
            "sett": 20,
            "threading": [
              { "type": "repeat", "times": 3, "label": "border", "of": [ { "type": "ends", "shafts": [1, 2] } ] },
              { "type": "multi-shaft-end", "shafts": [1, 3] }
            ],
            "colorOrder": [ { "type": "threads", "yarn": "navy", "count": 7 } ]
          },
          "weft": { "pieces": [ { "sections": [ {
            "picks": [ { "type": "lift", "picks": [[1, 3], []] } ],
            "colorOrder": [ { "type": "threads", "yarn": "navy" } ]
          } ] } ] },
          "extensions": { "mine": { "zoom": 2 }, "theirs": { "zoom": 3 } }
        }
    """.trimIndent()

    private fun message(text: String) = assertFailsWith<Wif2Exception> { Wif2.readDraft(text) }.message!!

    @Test
    fun readsADraft() {
        val draft = Wif2.readDraft(text)
        assertEquals("Café \"twill\"", draft.title)
        assertEquals(Loom.Shaft(4), draft.loom)
        assertEquals(LengthUnit.INCH, draft.units)
        assertEquals(
            listOf(
                ThreadingEntry.Repeat(3, listOf(ThreadingEntry.Ends(listOf(1, 2))), "border"),
                ThreadingEntry.MultiShaftEnd(listOf(1, 3)),
            ),
            draft.warp.threading,
        )
        assertEquals(listOf<PickEntry>(PickEntry.Lift(listOf(listOf(1, 3), emptyList()))), draft.weft.pieces[0].sections[0].picks)
    }

    @Test
    fun writesWhatItRead() {
        val draft = Wif2.readDraft(text)
        val written = Wif2.write(draft)
        val expected = JsonObject((Json.parseToJsonElement(text) as JsonObject) + ("\$schema" to JsonPrimitive(Wif2.DRAFT_SCHEMA)) + ("units" to JsonPrimitive("inch")) + ("weaveType" to JsonPrimitive("balanced")))
        assertEquals(expected.sameNumbers(), Json.parseToJsonElement(written).sameNumbers())
        assertEquals(draft.copy(schema = Wif2.DRAFT_SCHEMA), Wif2.readDraft(written))
        assertEquals(written, Wif2.write(Wif2.readDraft(written)))
    }

    @Test
    fun writesItsOwnSchemaAndVersionWhateverTheDraftHas() {
        val other = Wif2.readDraft(text.replaceFirst("\"wif\": \"2.0\",", "\"\$schema\": \"https://example.com/old.json\", \"wif\": \"2.0\","))
        assertEquals("https://example.com/old.json", other.schema)
        assertEquals(Wif2.write(Wif2.readDraft(text)), Wif2.write(other.copy(wif = "3.0")))
    }

    @Test
    fun writesTheFieldsInTheOrderOfTheGuide() {
        val root = Json.parseToJsonElement(Wif2.write(Wif2.readDraft(text))) as JsonObject
        assertEquals(listOf("\$schema", "wif", "title", "weaveType", "units", "loom", "yarns", "warp", "weft", "extensions"), root.keys.toList())
    }

    @Test
    fun readsAndWritesTheWeaveType() {
        assertEquals(WeaveType.BALANCED, Wif2.readDraft(text).weaveType)
        for ((name, type) in listOf("balanced", "warp-faced", "weft-faced", "double-weave", "double-width").zip(WeaveType.entries)) {
            val draft = Wif2.readDraft(text.replaceFirst("\"wif\": \"2.0\",", "\"wif\": \"2.0\", \"weaveType\": \"$name\","))
            assertEquals(type, draft.weaveType)
            assertEquals(type, Wif2.readDraft(Wif2.write(draft)).weaveType)
        }
    }

    @Test
    fun readsALaterVersionWithTheSameMajorVersionNumber() {
        for (version in listOf("2.1", "2.10")) {
            val draft = Wif2.readDraft(text.replaceFirst("\"wif\": \"2.0\",", "\"wif\": \"$version\", \"weaveType\": \"sparkly\","))
            assertEquals(version, draft.wif)
            assertEquals(WeaveType.UNKNOWN, draft.weaveType)
            assertEquals(Wif2.write(Wif2.readDraft(text)), Wif2.write(draft))
        }
    }

    /** What the reader says when the file has [version], which is JSON, as its version. */
    private fun withVersion(version: String) = message(text.replace("\"wif\": \"2.0\"", "\"wif\": $version"))

    @Test
    fun saysWhatIsWrongWithTheVersion() {
        assertTrue("has no" in message("{}"))
        for (version in listOf("null")) assertTrue("has no" in withVersion(version), version)
        for (version in listOf("2", "\"\"", "\"x\"", "[2]", "{}")) assertTrue("should be text" in withVersion(version), version)
        for (version in listOf("\"1.1\"")) assertTrue("older version" in withVersion(version), version)
        for (version in listOf("\"3.0\"", "\"20.0\"")) assertTrue("newer version of this program" in withVersion(version), version)
    }

    @Test
    fun refusesAWordThatCouldChangeTheCloth() {
        message(text.replaceFirst("\"wif\": \"2.0\",", "\"wif\": \"2.1\", \"units\": \"cubit\","))
        message(text.replaceFirst("\"wif\": \"2.0\",", "\"wif\": \"2.1\",").replace("\"rising\"", "\"sideways\""))
    }

    @Test
    fun ignoresAFieldItDoesNotKnow() {
        assertEquals(Wif2.readDraft(text), Wif2.readDraft(text.replaceFirst("\"wif\": \"2.0\",", "\"wif\": \"2.0\", \"sparkles\": [1, { \"type\": \"x\" }],")))
    }

    @Test
    fun refusesATypeItDoesNotKnow() {
        assertTrue("sparkle-end" in message(text.replace("multi-shaft-end", "sparkle-end")))
        assertTrue("jacquard" in message(text.replace("\"shaft\"", "\"jacquard\"")))
    }

    @Test
    fun saysWhenItIsNotADraft() {
        assertTrue("\"wif\"" in message("{}"))
        for (bad in listOf("", "[]", "null", "[WIF]\r\nVersion=1.1", "{ \"wif\": \"2.0\" }", text.dropLast(5), text.replace("[1, 3], []", "[1, \"x\"]"))) message(bad)
    }

    @Test
    fun aFileWithThousandsOfBracketsIsRefused() {
        assertTrue("too many brackets" in message("{ \"wif\": \"2.0\", \"x\": " + "[".repeat(100_000)))
        // Brackets in words do not count.
        assertEquals("[".repeat(500), Wif2.readDraft(text.replace("Caf\\u00e9 \\\"twill\\\"", "[".repeat(500))).title)
    }

    @Test
    fun aByteOrderMarkIsIgnored() {
        assertEquals(Wif2.readDraft(text), Wif2.readDraft("\uFEFF$text"))
    }

    @Test
    fun keepsOnlyTheProgramsOwnExtension() {
        val draft = Wif2.readDraft(text)
        assertEquals(setOf("mine"), draft.withOnlyExtension("mine").extensions?.keys)
        assertNull(draft.withOnlyExtension("nobody").extensions)
    }
}

/** Makes `20` and `20.0` the same, as they are in JSON. */
internal fun JsonElement.sameNumbers(): JsonElement = when (this) {
    is JsonObject -> JsonObject(mapValues { it.value.sameNumbers() })
    is JsonArray -> JsonArray(map { it.sameNumbers() })
    is JsonPrimitive -> if (isString) this else doubleOrNull?.let(::JsonPrimitive) ?: this
}
