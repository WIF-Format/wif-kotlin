package org.wifformat.wifyarn

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class WifYarnTest {
    private val collection = YarnCollection(
        title = "Cottons",
        mills = listOf(Mill("m", "Mill")),
        colorLists = listOf(
            ColorList(
                id = "c",
                mill = "m",
                colors = listOf(YarnColor("1", color = "#000000", basis = ColorBasis.FROM_PHOTO)),
                yarns = listOf(CollectionYarn("y", "Yarn", count = YarnCount(CountSystem.COTTON, 8.0, 2))),
            ),
        ),
    )
    private val text = WifYarn.write(collection)

    private fun message(text: String) = assertFailsWith<WifYarnException> { WifYarn.read(text) }.message!!

    @Test
    fun readsWhatItWrote() {
        assertEquals(collection.copy(schema = WifYarn.SCHEMA), WifYarn.read(text))
        assertEquals(text, WifYarn.write(WifYarn.read(text)))
    }

    @Test
    fun writesItsOwnSchemaAndVersionWhateverTheCollectionHas() {
        val other = WifYarn.read(text.replace(WifYarn.SCHEMA, "https://example.com/old.json"))
        assertEquals("https://example.com/old.json", other.schema)
        assertEquals(text, WifYarn.write(other.copy(wifYarns = "3.0")))
    }

    @Test
    fun writesTheVersionAndTheFieldsInOrder() {
        val root = Json.parseToJsonElement(text) as JsonObject
        assertEquals(listOf("\$schema", "wifYarns", "title", "mills", "colorLists"), root.keys.toList())
        assertEquals(JsonPrimitive("1.0"), root["wifYarns"])
    }

    @Test
    fun ignoresAFieldItDoesNotKnowAndAByteOrderMark() {
        val changed = "\uFEFF" + text.replaceFirst("\"title\":", "\"sparkles\": [1, { \"a\": 2 }], \"title\":")
        assertEquals(WifYarn.read(text), WifYarn.read(changed))
    }

    @Test
    fun readsALaterVersionWithWordsItDoesNotKnow() {
        val later = text.replace("\"1.0\"", "\"1.1\"").replace("\"from-photo\"", "\"from-memory\"").replace("\"cotton\"", "\"silk\"")
        val read = WifYarn.read(later)
        assertEquals("1.1", read.wifYarns)
        val list = read.colorLists[0]
        assertEquals(ColorBasis.UNKNOWN, list.colors[0].basis)
        assertEquals(CountSystem.UNKNOWN, list.yarns[0].count?.system)
        val written = WifYarn.read(WifYarn.write(read))
        assertEquals("1.0", written.wifYarns)
        assertEquals(null, written.colorLists[0].yarns[0].count)
    }

    @Test
    fun keepsACraftItDoesNotKnow() {
        val list = collection.colorLists[0]
        val yarn = list.yarns[0].copy(crafts = listOf(Crafts.WEAVING, "rug-hooking"), setts = listOf(SuggestedSett(endsPerCentimeter = 8.0)))
        val changed = collection.copy(colorLists = listOf(list.copy(yarns = listOf(yarn))))
        assertEquals(yarn, WifYarn.read(WifYarn.write(changed)).colorLists[0].yarns[0])
    }

    /** What the reader says when the file has [version], which is JSON, as its version. */
    private fun withVersion(version: String) = message(text.replace("\"wifYarns\": \"1.0\"", "\"wifYarns\": $version"))

    @Test
    fun saysWhatIsWrongWithTheVersion() {
        assertTrue("has no" in message("{}"))
        for (version in listOf("null")) assertTrue("has no" in withVersion(version), version)
        for (version in listOf("2", "\"\"", "\"x\"", "[2]", "{}")) assertTrue("should be text" in withVersion(version), version)
        for (version in listOf("\"0.9\"")) assertTrue("older version" in withVersion(version), version)
        for (version in listOf("\"2.0\"", "\"10.0\"")) assertTrue("newer version of this program" in withVersion(version), version)
    }

    @Test
    fun saysWhenItIsNotAYarnCollection() {
        assertTrue("\"wifYarns\"" in message("{ \"wif\": \"2.0\" }"))
        for (bad in listOf("", "[]", "null", "{ \"wifYarns\": \"1.0\" }", text.dropLast(5))) message(bad)
        assertTrue("too many brackets" in message("{ \"wifYarns\": \"1.0\", \"x\": " + "[".repeat(100_000)))
    }
}

/** Makes `20` and `20.0` the same, as they are in JSON. */
internal fun JsonElement.sameNumbers(): JsonElement = when (this) {
    is JsonObject -> JsonObject(mapValues { it.value.sameNumbers() })
    is JsonArray -> JsonArray(map { it.sameNumbers() })
    is JsonPrimitive -> if (isString) this else doubleOrNull?.let(::JsonPrimitive) ?: this
}
