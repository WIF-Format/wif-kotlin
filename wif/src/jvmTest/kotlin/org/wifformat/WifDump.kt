package org.wifformat

/**
 * A plain JSON view of what a [WifDocument] means, for the expected results of the malformed-file
 * tests. It shows the values a program would use (defaults applied, colors in 0–255), so another
 * WIF library can check itself against the same files. Diagnostic messages are this library's own
 * wording; a port should compare the values, not the messages.
 */
internal object WifDump {

    fun json(doc: WifDocument, written: WifWriteResult): String {
        val out = StringBuilder("{\n")
        fun field(name: String, value: String, last: Boolean = false) {
            out.append("  ").append(quote(name)).append(": ").append(value).append(if (last) "\n" else ",\n")
        }
        field("\$schema", quote("expected.schema.json"))
        val h = doc.header
        field("header", obj("version" to str(h?.version), "sourceProgram" to str(h?.sourceProgram),
            "sourceVersion" to str(h?.sourceVersion), "date" to str(h?.date), "developers" to str(h?.developers)))
        field("text", obj("title" to str(doc.text?.title), "author" to str(doc.text?.author)))
        field("notes", rows(doc.notes) { str(it) })
        val w = doc.weaving
        field("weaving", obj("shafts" to num(w?.shafts), "treadles" to num(w?.treadles), "risingShed" to bool(w?.risingShed)))
        field("colors", rows(WifRows.of(doc.colorTable.numbers.associateWith { doc.rgb(it)!! })) { "[${it.r},${it.g},${it.b}]" })
        for ((side, t) in listOf("warp" to doc.warp, "weft" to doc.weft)) {
            val s = t.settings
            field(side, obj("threads" to num(s?.threads), "color" to num(s?.color), "units" to str(s?.units?.name),
                "spacing" to real(s?.spacing), "thickness" to real(s?.thickness)))
        }
        field("ends", list(doc.warpEnds().map {
            obj("end" to num(it.number), "shafts" to ints(it.shafts), "color" to num(it.color),
                "spacing" to real(it.spacing), "thickness" to real(it.thickness))
        }))
        field("picks", list(doc.weftPicks().map {
            obj("pick" to num(it.number), "treadles" to ints(it.treadles), "lift" to ints(it.liftShafts),
                "color" to num(it.color), "spacing" to real(it.spacing), "thickness" to real(it.thickness))
        }))
        field("tieup", rows(doc.tieup, ::ints))
        val other = doc.file.sections.map { it.canonicalName }.filter { it !in WifSections.STANDARD }
        field("otherSections", "[" + other.joinToString(", ") { quote(it) } + "]")
        field("readDiagnostics", list(doc.diagnostics.map { quote(it.toString()) }))
        field("writeDiagnostics", list(written.diagnostics.map { quote(it.toString()) }), last = true)
        return out.append("}\n").toString()
    }

    private fun obj(vararg fields: Pair<String, String>): String =
        fields.joinToString(", ", "{", "}") { (k, v) -> "${quote(k)}: $v" }

    private fun list(items: List<String>): String =
        if (items.isEmpty()) "[]" else items.joinToString(",\n    ", "[\n    ", "\n  ]")

    private fun <T : Any> rows(rows: WifRows<T>, format: (T) -> String): String =
        rows.numbers.joinToString(", ", "{", "}") { "${quote(it.toString())}: ${format(rows[it]!!)}" }

    private fun ints(values: List<Int>): String = values.joinToString(",", "[", "]")
    private fun num(value: Int?): String = value?.toString() ?: "null"
    private fun real(value: Double?): String = value?.let(WifValues::format) ?: "null"
    private fun bool(value: Boolean?): String = value?.toString() ?: "null"
    private fun str(value: String?): String = value?.let(::quote) ?: "null"

    private fun quote(text: String): String = buildString {
        append('"')
        for (c in text) when {
            c == '"' -> append("\\\"")
            c == '\\' -> append("\\\\")
            c < ' ' -> append("\\u").append(c.code.toString(16).padStart(4, '0'))
            else -> append(c)
        }
        append('"')
    }
}
