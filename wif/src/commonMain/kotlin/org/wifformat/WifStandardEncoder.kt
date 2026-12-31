package org.wifformat

import org.wifformat.WifSections.COLOR_PALETTE
import org.wifformat.WifSections.COLOR_TABLE
import org.wifformat.WifSections.CONTENTS
import org.wifformat.WifSections.LIFTPLAN
import org.wifformat.WifSections.NOTES
import org.wifformat.WifSections.TEXT
import org.wifformat.WifSections.THREADING
import org.wifformat.WifSections.TIEUP
import org.wifformat.WifSections.TREADLING
import org.wifformat.WifSections.WEAVING
import org.wifformat.WifSections.WIF

/** Encodes a [WifDocument] as WIF 1.1 text. Never throws on content; problems go to [diagnostics]. */
internal class WifStandardEncoder(private val options: WifWriter, private val doc: WifDocument) {

    private val diagnostics = Diagnostics()

    /** Canonical name -> section, in the order they are written. */
    private val sections = LinkedHashMap<String, WifSectionBuilder>()

    /** The counts as written, which the per-thread rows are checked against. */
    private val threadCounts = HashMap<String, Int>()
    private var shaftCount: Int? = null
    private var treadleCount: Int? = null

    fun encode(): WifWriteResult {
        // Created first so they keep their place at the top, whatever is filled in later.
        section(WIF)
        section(CONTENTS)
        writeHeader()
        writeText()
        writeWeaving()
        writeColors()
        for (side in WifSections.SIDES) writeSettings(side, threads(side))
        writeStructure()
        for (side in WifSections.SIDES) writeThreadRows(side, threads(side))
        val produced = writeExtensions()
        copyOtherSections(produced)
        writeContents()
        return WifWriteResult(render(), diagnostics.list)
    }

    private fun threads(side: String): WifThreads = if (side == "WARP") doc.warp else doc.weft

    private fun section(name: String): WifSectionBuilder =
        sections.getOrPut(canonicalSectionName(name)) { WifSectionBuilder(name) }

    // region Standard sections

    private fun writeHeader() {
        val header = doc.header
        val out = section(WIF)
        out.put("Version", "1.1")
        val version = header?.version
        if (version != null && version != "1.1") {
            diagnostics.info("Version was '$version'; written as 1.1", WIF)
        }
        val program = header?.sourceProgram?.let { text("Source Program", it, WIF) }
        if (program.isNullOrEmpty()) diagnostics.warn("No Source Program; the format requires one", WIF)
        out.put("Source Program", program)
        out.put("Source Version", header?.sourceVersion?.let { text("Source Version", it, WIF) })
        header?.developers?.let { developers ->
            if ('@' in developers) {
                diagnostics.info("Developers looks like an e-mail address; not written", WIF)
            } else {
                out.put("Developers", text("Developers", developers, WIF))
            }
        }
        val date = header?.date?.let { text("Date", it, WIF) }
        if (date.isNullOrEmpty()) diagnostics.warn("No Date; the format requires one", WIF)
        out.put("Date", date)
    }

    private fun writeText() {
        doc.text?.let { t ->
            val out = section(TEXT)
            out.put("Title", t.title?.let { text("Title", it, TEXT) })
            out.put("Author", t.author?.let { text("Author", it, TEXT) })
        }
        val out = section(NOTES)
        for (number in doc.notes.numbers) out.row(number, text("Note line $number", doc.notes[number]!!, NOTES))
    }

    private fun writeWeaving() {
        val weaving = doc.weaving
        val hasDraft = listOf(doc.threading, doc.tieup, doc.treadling, doc.liftplan).any { !it.isEmpty() }
        if (weaving == null && !hasDraft) return

        var shafts = weaving?.shafts
        if (shafts == null || shafts <= 0) {
            val used = (doc.threading.asMap().values + doc.tieup.asMap().values + doc.liftplan.asMap().values)
                .flatten().maxOrNull() ?: 0
            if (used > 0) {
                diagnostics.warn("No shaft count; wrote $used, the highest shaft used", WEAVING)
                shafts = used
            } else {
                diagnostics.warn("No shaft count; the format requires one", WEAVING)
                shafts = null
            }
        }
        var treadles = weaving?.treadles?.takeIf { it > 0 }
        if (treadles == null) {
            val used = maxOf(doc.tieup.maxNumber, doc.treadling.asMap().values.flatten().maxOrNull() ?: 0)
            treadles = if (used > 0) used else shafts
            if (treadles != null) diagnostics.info("No treadle count; wrote $treadles", WEAVING)
        }
        val out = section(WEAVING)
        shaftCount = shafts
        treadleCount = treadles
        out.put("Shafts", shafts)
        out.put("Treadles", treadles)
        out.put("Rising Shed", weaving?.risingShed ?: true)
    }

    private fun writeColors() {
        val table = doc.colorTable
        if (table.isEmpty()) {
            if (doc.colorPalette != null) diagnostics.info("[COLOR PALETTE] has no [COLOR TABLE]; neither written", COLOR_PALETTE)
            val usesColor = WifSections.SIDES.any { side ->
                val t = threads(side)
                !t.colors.isEmpty() || t.settings?.color != null
            }
            if (usesColor) diagnostics.warn("Threads refer to colors but there is no color table")
            return
        }
        val range = doc.colorPalette?.range ?: WifColorRange.EIGHT_BIT
        val entries = table.maxNumber
        doc.colorPalette?.entries?.let {
            if (it != entries) diagnostics.info("Palette Entries was $it; wrote $entries, the table's size", COLOR_PALETTE)
        }
        section(COLOR_PALETTE).apply {
            put("Entries", entries)
            put("Range", listOf(range.min, range.max))
        }
        val out = section(COLOR_TABLE)
        val outOfRange = ArrayList<Int>()
        for (number in table.numbers) {
            val c = table[number]!!
            if (listOf(c.r, c.g, c.b).any { it !in range.min..range.max }) outOfRange += number
            out.row(number, listOf(c.r, c.g, c.b).joinToString(","))
        }
        if (outOfRange.isNotEmpty()) {
            diagnostics.warn("Colors $outOfRange are outside Range=${range.min},${range.max}", COLOR_TABLE)
        }
        for (side in WifSections.SIDES) {
            val t = threads(side)
            val missing = (t.colors.asMap().values + listOfNotNull(t.settings?.color)).filter { table[it] == null }.distinct()
            if (missing.isNotEmpty()) diagnostics.warn("Color indices not in the color table: ${missing.sorted()}", side)
        }
    }

    private fun writeSettings(side: String, t: WifThreads) {
        val s = t.settings
        val rows = if (side == "WARP") listOf(doc.threading) else listOf(doc.treadling, doc.liftplan)
        val counted = (rows + listOf(t.colors, t.spacing, t.thickness)).maxOf { it.maxNumber }
        if (s == null && counted == 0) return

        val out = section(side)
        var count = s?.threads?.takeIf { it > 0 }
        if (count == null && counted > 0) {
            diagnostics.info("No thread count; wrote $counted, the highest row", side)
            count = counted
        }
        count?.let { threadCounts[side] = it }
        out.put("Threads", count)
        out.put("Color", s?.color)

        val hasMeasures = s?.spacing != null || s?.thickness != null || !t.spacing.isEmpty() || !t.thickness.isEmpty()
        when (s?.units) {
            WifUnits.INCHES -> out.put("Units", "Inches")
            WifUnits.CENTIMETERS -> out.put("Units", "Centimeters")
            WifUnits.DECIPOINTS -> {
                diagnostics.info("Units=Decipoints is read differently by different programs; written as Inches", side)
                out.put("Units", "Inches")
            }
            null -> if (hasMeasures) diagnostics.warn("Spacing or thickness without Units; the format requires Units", side)
        }
        out.put("Spacing", measure(s?.spacing, "Spacing", side))
        out.put("Thickness", measure(s?.thickness, "Thickness", side))
        if (s?.spacingZoom != null || s?.thicknessZoom != null) {
            diagnostics.info("Spacing Zoom and Thickness Zoom were never implemented; not written", side)
        }
    }

    private fun writeStructure() {
        val threading = withinThreads(doc.threading, "WARP", THREADING)
        val treadling = withinThreads(doc.treadling, "WEFT", TREADLING)
        val liftplan = withinThreads(
            if (doc.liftplan.isEmpty() && options.deriveLiftplan) derivedLiftplan() else doc.liftplan, "WEFT", LIFTPLAN,
        )
        checkAbove(shaftCount, "shaft", THREADING, threading)
        checkAbove(shaftCount, "shaft", TIEUP, doc.tieup)
        checkAbove(shaftCount, "shaft", LIFTPLAN, liftplan)
        checkAbove(treadleCount, "treadle", TREADLING, treadling)
        if (!doc.liftplan.isEmpty() && !doc.tieup.isEmpty() && !treadling.isEmpty()) {
            val differ = (treadling.numbers + liftplan.numbers).distinct().sorted().filter { pick ->
                (treadling[pick] ?: emptyList()).flatMap { doc.tieup[it] ?: emptyList() }.toSet() != (liftplan[pick] ?: emptyList()).toSet()
            }
            // Both are written as given; readers are told to prefer the tie-up and treadling.
            if (differ.isNotEmpty()) diagnostics.info("The lift plan differs from the tie-up and treadling at picks ${describe(differ)}", LIFTPLAN)
        }

        // An empty list is written as "0", WIF's "none", rather than as an empty value.
        section(THREADING).rows(threading) { WifValues.format(it.ifEmpty { listOf(0) }) }
        section(TIEUP).rows(doc.tieup) { WifValues.format(it.ifEmpty { listOf(0) }) }
        section(TREADLING).rows(treadling) { WifValues.format(it.ifEmpty { listOf(0) }) }
        section(LIFTPLAN).rows(liftplan) { WifValues.format(it.ifEmpty { listOf(0) }) }
    }

    /**
     * Readers ignore rows past `Threads=`, but some programs add every row they find, so writing them
     * would make programs disagree about the draft. They are left out.
     */
    private fun <T : Any> withinThreads(rows: WifRows<T>, side: String, name: String): WifRows<T> {
        val count = threadCounts[side] ?: return rows
        if (rows.maxNumber <= count) return rows
        val past = rows.numbers.filter { it > count }
        diagnostics.info("Rows ${describe(past)} are past Threads=$count; not written", name)
        return WifRows.of(rows.asMap().filterKeys { it <= count })
    }

    private fun checkAbove(limit: Int?, what: String, name: String, rows: WifRows<List<Int>>) {
        if (limit == null) return
        val bad = rows.asMap().filterValues { values -> values.any { it > limit } }.keys.sorted()
        if (bad.isNotEmpty()) {
            diagnostics.warn("Rows ${describe(bad)} use a $what above ${what.replaceFirstChar { it.uppercase() }}s=$limit", name)
        }
    }

    private fun describe(numbers: List<Int>): String =
        if (numbers.size > 10) numbers.take(10).toString().dropLast(1) + ", ...]" else numbers.toString()

    /** For each treadling row, the shafts tied to its treadles. Empty without both a tie-up and treadling. */
    private fun derivedLiftplan(): WifRows<List<Int>> {
        if (doc.tieup.isEmpty() || doc.treadling.isEmpty()) return WifRows.empty()
        val out = LinkedHashMap<Int, List<Int>>()
        for ((pick, treadles) in doc.treadling.asMap()) {
            out[pick] = treadles.flatMap { doc.tieup[it] ?: emptyList() }.distinct().sorted()
        }
        return WifRows.of(out)
    }

    private fun writeThreadRows(side: String, t: WifThreads) {
        section("$side COLORS").rows(withinThreads(t.colors, side, "$side COLORS")) { it.toString() }
        section("$side SPACING").rows(withinThreads(measures(t.spacing, "$side SPACING"), side, "$side SPACING"), WifValues::format)
        section("$side THICKNESS").rows(withinThreads(measures(t.thickness, "$side THICKNESS"), side, "$side THICKNESS"), WifValues::format)
        if (!t.spacingZoom.isEmpty() || !t.thicknessZoom.isEmpty()) {
            diagnostics.info("The zoom sections were never implemented; not written", side)
        }
    }

    // endregion

    // region Extensions and copied sections

    /** Writes every extension value and returns the canonical names of the sections they produced. */
    private fun writeExtensions(): Set<String> {
        val produced = HashSet<String>()
        for ((extension, value) in doc.extensions) {
            @Suppress("UNCHECKED_CAST")
            val encoded = try {
                (extension as WifExtension<Any>).encode(value, doc)
            } catch (e: Exception) {
                diagnostics.error(
                    "Extension ${extension::class.simpleName ?: "?"} failed to write: ${e.message ?: e::class.simpleName}; " +
                        "its sections are kept as they were read",
                )
                null
            } ?: continue

            for (s in encoded) {
                val name = s.canonicalName
                when {
                    name in WifSections.OBSOLETE ->
                        diagnostics.warn("Extensions cannot write an obsolete section; not written", name)
                    name == CONTENTS || name == WIF ->
                        diagnostics.warn("Extensions cannot write this section; not written", name)
                    else -> {
                        produced += name
                        val out = section(s.name)
                        for (line in s.lines) {
                            if (!out.copy(line)) diagnostics.warn("Keyline '${line.key}' already written; extension value ignored", name)
                        }
                    }
                }
            }
        }
        return produced
    }

    /** The program's own private sections, and everybody else's if [WifWriter.keepUnknownSections] is on. */
    private fun copyOtherSections(produced: Set<String>) {
        for (s in doc.file.sections) {
            val name = s.canonicalName
            if (name in WifSections.STANDARD || name in WifSections.OBSOLETE || name in produced || s.isEmpty) continue
            if (!options.keepUnknownSections && s.sourceId !in doc.ownSourceIds) {
                diagnostics.info("Another program's section; not written", name)
                continue
            }
            val out = section(s.name)
            for (line in s.lines) {
                // Other readers take any line that starts with '[' as the start of a new section.
                if ((line.key ?: line.value).startsWith('[')) {
                    diagnostics.warn("Line ${line.lineNumber} starts with '[', which other programs read as a new section; not written", name)
                } else {
                    out.copy(line)
                }
            }
        }
    }

    private fun writeContents() {
        val out = section(CONTENTS)
        for ((name, s) in sections) {
            if (name != WIF && name != CONTENTS && !s.isEmpty) out.put(name, true)
        }
    }

    // endregion

    private fun render(): String {
        val eol = options.lineEnding
        val out = StringBuilder()
        for (builder in sections.values) {
            if (builder.isEmpty) continue
            if (out.isNotEmpty()) out.append(eol)
            out.append('[').append(builder.name).append(']').append(eol)
            for (line in builder.build().lines) {
                if (line.key != null) out.append(line.key).append('=')
                out.append(line.value).append(eol)
            }
        }
        return out.toString()
    }

    /** [value] for a text keyline; reports it if line breaks have to become spaces. */
    private fun text(what: String, value: String, section: String): String {
        if (WifSectionBuilder.needsCleaning(value)) diagnostics.info("$what had line breaks; written as spaces", section)
        return value
    }

    private fun measure(value: Double?, key: String, section: String): Double? {
        if (value == null) return null
        if (!value.isFinite() || value < 0) {
            diagnostics.warn("$key value $value is not valid; not written", section)
            return null
        }
        return value
    }

    private fun measures(rows: WifRows<Double>, section: String): WifRows<Double> {
        val bad = rows.asMap().filterValues { !it.isFinite() || it < 0 }.keys
        if (bad.isEmpty()) return rows
        diagnostics.warn("Rows ${bad.sorted()} are not valid measurements; not written", section)
        return WifRows.of(rows.asMap().filterKeys { it !in bad })
    }
}
