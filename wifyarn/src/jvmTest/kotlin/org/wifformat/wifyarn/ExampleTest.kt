package org.wifformat.wifyarn

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

/** The example file of the guide: see the README in the folder. */
class ExampleTest {
    /** Fails if a field of the format is missing from the model, because it would be lost here. */
    @Test
    fun nothingIsLostOrChanged() {
        val text = checkNotNull(javaClass.getResource("/yarn-examples/example-mill.wifyarn")).readText()
        val written = WifYarn.write(WifYarn.read(text))
        assertEquals(Json.parseToJsonElement(text).sameNumbers(), Json.parseToJsonElement(written).sameNumbers())
    }
}
