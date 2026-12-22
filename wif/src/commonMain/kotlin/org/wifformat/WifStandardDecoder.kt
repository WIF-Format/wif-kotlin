package org.wifformat

/** Decodes the WIF 1.1 sections of a [WifFile]. Never throws; problems go to [diagnostics]. */
internal class WifStandardDecoder(private val file: WifFile, private val diagnostics: Diagnostics) {

    fun decode(): WifDocument {
        reportUnknownSections()
        when {
            file.sections.isEmpty() -> diagnostics.warn("No sections found; this is not a WIF file")
            section(WIF) == null -> diagnostics.warn("Missing the required [WIF] section")
        }

        val colorTable = rows(COLOR_TABLE) { v ->
            WifValues.intList(v)?.takeIf { it.size >= 3 }?.let { WifColor(it[0], it[1], it[2]) }
        }
        val document = WifDocument(
            header = section(WIF)?.let {
                WifHeader(
                    version = it.string("Version"),
                    date = it.string("Date"),
                    sourceProgram = it.string("Source Program"),
                    sourceVersion = it.string("Source Version"),
                    developers = it.string("Developers")?.let { value ->
                        if ('@' in value) {
                            diagnostics.info("Developers holds an e-mail address; not read", WIF, it.line("Developers")?.lineNumber)
                            null
                        } else {
                            value
                        }
                    },
                )
            },
            contents = section(CONTENTS)?.let { s ->
                s.keys.mapNotNull { key -> s.boolean(key)?.let { canonicalSectionName(key) to it } }.toMap()
            } ?: emptyMap(),
            text = section(TEXT)?.let { WifText(title = it.string("Title"), author = it.string("Author")) },
            notes = section(NOTES)?.stringRows() ?: WifRows.empty(),
            weaving = section(WEAVING)?.let {
                WifWeaving(
                    shafts = it.positiveOrWarn("Shafts"),
                    treadles = it.positiveOrWarn("Treadles"),
                    risingShed = it.booleanOrWarn("Rising Shed"),
                )
            },
            colorPalette = section(COLOR_PALETTE)?.let {
                WifColorPalette(entries = it.positiveOrWarn("Entries"), range = it.colorRange())
            },
            colorTable = colorTable,
            warp = threads("WARP"),
            weft = threads("WEFT"),
            threading = shaftRows(THREADING),
            tieup = shaftRows(TIEUP),
            treadling = shaftRows(TREADLING),
            liftplan = shaftRows(LIFTPLAN),
            file = file,
        )
        checkRowsWithinThreadCounts(document)
        checkColorIndices(document)
        checkShaftAndTreadleNumbers(document)
        checkLiftplanAgreesWithTreadling(document)
        checkContents(document)
        // In file order; problems that are not tied to a line come after the ones that are.
        document.diagnosticLog += diagnostics.list.sortedBy { it.lineNumber ?: Int.MAX_VALUE }
        return document
    }

    /** A present, non-empty section, or `null` — WIF treats an empty section as absent. */
    private fun section(name: String): WifSection? = file.section(name)?.takeUnless { it.isEmpty }

    private fun threads(side: String): WifThreads {
        val settings = section(side)?.let { s ->
            val color = s.raw("Color")?.let(WifValues::intList)
            if (s.has("Color") && color == null) warn(s, "Color")
            for (key in listOf("Symbol", "Symbol Number")) {
                s.line(key)?.let { diagnostics.info("Symbols are not supported; $key ignored", s.canonicalName, it.lineNumber) }
            }
            WifThreadSettings(
                threads = s.positiveOrWarn("Threads"),
                color = color?.firstOrNull(),
                colorRgb = color?.takeIf { it.size >= 4 }?.let { WifColor(it[1], it[2], it[3]) },
                units = s.string("Units")?.let { raw ->
                    WifUnits.parse(raw).also { if (it == null) warn(s, "Units") }
                },
                spacing = s.measureOrWarn("Spacing"),
                thickness = s.measureOrWarn("Thickness"),
                spacingZoom = s.intOrWarn("Spacing Zoom"),
                thicknessZoom = s.intOrWarn("Thickness Zoom"),
            )
        }
        return WifThreads(
            settings = settings,
            // Read only the index; a trailing ",R,G,B" is obsolete since 1.1.
            colors = rows("$side COLORS") { WifValues.int(WifValues.stripComment(it).substringBefore(',')) },
            spacing = realRows("$side SPACING"),
            thickness = realRows("$side THICKNESS"),
            spacingZoom = rows("$side SPACING ZOOM", WifValues::int),
            thicknessZoom = rows("$side THICKNESS ZOOM", WifValues::int),
        )
    }

    /** Shaft / treadle lists with the "unused" 0 dropped. */
    private fun shaftRows(name: String): WifRows<List<Int>> =
        rows(name) { v -> WifValues.intList(v)?.filter { it > 0 } }

    /** Rows of [name] through [parse]; a row that does not parse is skipped with a warning. */
    private fun <T : Any> rows(name: String, parse: (String) -> T?): WifRows<T> {
        val s = section(name) ?: return WifRows.empty()
        val out = LinkedHashMap<Int, T>()
        for ((number, line) in s.rowLineMap) {
            val value = parse(line.value)
            if (value == null) {
                diagnostics.warn("Row $number value '${line.value}' is not valid; skipped", s.canonicalName, line.lineNumber)
            } else {
                out[number] = value
            }
        }
        return WifRows(out)
    }

    private fun WifSection.colorRange(): WifColorRange? {
        if (!has("Range")) return null
        val values = intList("Range")
        if (values == null || values.size != 2 || values[1] <= values[0]) {
            warn(this, "Range")
            return null
        }
        return WifColorRange(values[0], values[1])
    }

    private fun WifSection.intOrWarn(key: String): Int? =
        if (string(key) == null) null else int(key).also { if (it == null) warn(this, key) }

    private fun WifSection.doubleOrWarn(key: String): Double? {
        val raw = string(key) ?: return null
        val value = double(key)
        if (value == null) warn(this, key) else if (WifValues.isDecimalComma(raw)) decimalComma(this, line(key)?.lineNumber, key, raw)
        return value
    }

    /** The format requires these to be above 0. A value of 0 or less is reported and treated as missing. */
    private fun WifSection.positiveOrWarn(key: String): Int? {
        val value = intOrWarn(key) ?: return null
        if (value > 0) return value
        diagnostics.warn("$key=$value must be above 0; ignored", canonicalName, line(key)?.lineNumber)
        return null
    }

    /** Spacing and thickness cannot be below 0. A negative value is reported and treated as missing. */
    private fun WifSection.measureOrWarn(key: String): Double? {
        val value = doubleOrWarn(key) ?: return null
        if (value >= 0) return value
        diagnostics.warn("$key=${line(key)?.value} cannot be below 0; ignored", canonicalName, line(key)?.lineNumber)
        return null
    }

    private fun realRows(name: String): WifRows<Double> {
        val parsed = rows(name, WifValues::double)
        val negative = parsed.asMap().filterValues { it < 0 }.keys.sorted()
        if (negative.isNotEmpty()) diagnostics.warn("Rows $negative are below 0; skipped", name)
        val rows = if (negative.isEmpty()) parsed else WifRows.of(parsed.asMap().filterValues { it >= 0 })
        val s = section(name) ?: return rows
        val comma = s.rowLineMap.values.filter { WifValues.isDecimalComma(it.value) }
        if (comma.isNotEmpty()) decimalComma(s, comma.first().lineNumber, "Rows", comma.first().value)
        return rows
    }

    private fun decimalComma(section: WifSection, line: Int?, what: String, raw: String) {
        diagnostics.info("$what value '$raw' uses a decimal comma; read as a decimal point", section.canonicalName, line)
    }

    private fun WifSection.booleanOrWarn(key: String): Boolean? =
        if (string(key) == null) null else boolean(key).also { if (it == null) warn(this, key) }

    private fun warn(section: WifSection, key: String) {
        val line = section.line(key)
        diagnostics.warn("$key value '${line?.value}' is not valid; ignored", section.canonicalName, line?.lineNumber)
    }

    private fun reportUnknownSections() {
        for (s in file.sections) {
            val name = s.canonicalName
            when {
                name in UNSUPPORTED -> diagnostics.info("Symbols are not supported; section ignored", name)
                s.isPrivate || name in STANDARD -> Unit
                name in OBSOLETE -> diagnostics.info("Obsolete section ignored", name)
                else -> diagnostics.info("Section is not part of WIF 1.1; ignored", name)
            }
        }
    }

    private fun checkRowsWithinThreadCounts(doc: WifDocument) {
        fun check(count: Int?, name: String, rows: WifRows<*>) {
            if (count != null && rows.maxNumber > count) {
                diagnostics.info("Has rows past Threads=$count (up to ${rows.maxNumber})", name)
            }
        }
        val ends = doc.warp.settings?.threads
        val picks = doc.weft.settings?.threads
        check(ends, THREADING, doc.threading)
        check(ends, "WARP COLORS", doc.warp.colors)
        check(picks, TREADLING, doc.treadling)
        check(picks, LIFTPLAN, doc.liftplan)
        check(picks, "WEFT COLORS", doc.weft.colors)
    }

    /** Shafts above `Shafts=` and treadles above `Treadles=` are kept, but programs disagree on what they mean. */
    private fun checkShaftAndTreadleNumbers(doc: WifDocument) {
        fun check(limit: Int?, what: String, name: String, rows: WifRows<List<Int>>) {
            if (limit == null) return
            val bad = rows.asMap().filterValues { values -> values.any { it > limit } }.keys.sorted()
            if (bad.isNotEmpty()) diagnostics.warn("Rows $bad use a $what above ${what.replaceFirstChar { it.uppercase() }}s=$limit", name)
        }
        val shafts = doc.weaving?.shafts
        val treadles = doc.weaving?.treadles
        check(shafts, "shaft", THREADING, doc.threading)
        check(shafts, "shaft", TIEUP, doc.tieup)
        check(shafts, "shaft", LIFTPLAN, doc.liftplan)
        check(treadles, "treadle", TREADLING, doc.treadling)
        // An empty row past the count (some programs write "25=0" for 24 treadles) ties nothing, so it is harmless.
        val extra = doc.tieup.asMap().filter { (treadle, shafts) -> treadles != null && treadle > treadles && shafts.isNotEmpty() }
        if (extra.isNotEmpty()) diagnostics.warn("Treadles ${extra.keys.sorted()} are past Treadles=$treadles", TIEUP)
    }

    /** A file with both may disagree; readers are told to prefer the tie-up and treadling. */
    private fun checkLiftplanAgreesWithTreadling(doc: WifDocument) {
        if (doc.liftplan.isEmpty() || doc.tieup.isEmpty() || doc.treadling.isEmpty()) return
        val picks = (doc.treadling.numbers + doc.liftplan.numbers).distinct().sorted()
        val differ = picks.filter { pick ->
            val fromTreadles = (doc.treadling[pick] ?: emptyList()).flatMap { doc.tieup[it] ?: emptyList() }.toSet()
            fromTreadles != (doc.liftplan[pick] ?: emptyList()).toSet()
        }
        if (differ.isNotEmpty()) {
            val shown = if (differ.size > 10) differ.take(10).toString().dropLast(1) + ", ...]" else differ.toString()
            diagnostics.info("The lift plan differs from the tie-up and treadling at picks $shown", LIFTPLAN)
        }
    }

    /** `[CONTENTS]` is only advisory, but a wrong one is a common reason other programs reject a file. */
    private fun checkContents(doc: WifDocument) {
        val contents = section(CONTENTS) ?: return
        val listed = doc.contents.filterValues { it }.keys
        val present = file.sections.filter { !it.isEmpty }.map { it.canonicalName }.filter { it != WIF && it != CONTENTS }.toSet()
        val notThere = (listed - present).sorted()
        val notListed = (present - listed).sorted()
        val unreadable = contents.keys.filter { contents.boolean(it) == null }
        val problems = buildList {
            if (notThere.isNotEmpty()) add("lists $notThere, which the file does not have")
            if (notListed.isNotEmpty()) add("leaves out $notListed")
            if (unreadable.isNotEmpty()) add("has values that are not true or false for $unreadable")
        }
        if (problems.isNotEmpty()) diagnostics.info("[CONTENTS] ${problems.joinToString("; ")}", CONTENTS, contents.lines.firstOrNull()?.lineNumber)
    }

    private fun checkColorIndices(doc: WifDocument) {
        if (doc.colorTable.isEmpty()) {
            val usesColor = doc.warp.colors.size + doc.weft.colors.size > 0 ||
                doc.warp.settings?.color != null || doc.weft.settings?.color != null
            if (usesColor) diagnostics.warn("Threads reference colors but there is no [COLOR TABLE]")
            return
        }
        for ((side, threads) in listOf("WARP" to doc.warp, "WEFT" to doc.weft)) {
            val bad = (threads.colors.asMap().values + listOfNotNull(threads.settings?.color))
                .filter { doc.colorTable[it] == null }.distinct()
            if (bad.isNotEmpty()) diagnostics.warn("Color indices not in [COLOR TABLE]: ${bad.sorted()}", side)
        }
    }

    private companion object {
        const val WIF = WifSections.WIF
        const val CONTENTS = WifSections.CONTENTS
        const val TEXT = WifSections.TEXT
        const val NOTES = WifSections.NOTES
        const val WEAVING = WifSections.WEAVING
        const val COLOR_PALETTE = WifSections.COLOR_PALETTE
        const val COLOR_TABLE = WifSections.COLOR_TABLE
        const val THREADING = WifSections.THREADING
        const val TIEUP = WifSections.TIEUP
        const val TREADLING = WifSections.TREADLING
        const val LIFTPLAN = WifSections.LIFTPLAN
        val STANDARD = WifSections.STANDARD
        val OBSOLETE = WifSections.OBSOLETE
        val UNSUPPORTED = WifSections.UNSUPPORTED

    }
}
