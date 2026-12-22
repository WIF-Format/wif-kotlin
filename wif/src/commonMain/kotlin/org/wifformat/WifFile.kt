package org.wifformat

/**
 * A WIF file split into sections, with no WIF 1.1 meaning applied yet.
 *
 * Section lookup is case- and whitespace-insensitive. A section header that appears twice has its
 * bodies merged into one [WifSection]. Sections with no body lines are kept here (so a caller can see
 * them) but the standard decoder treats them as absent.
 */
public class WifFile internal constructor(
    /** Every section in first-seen order. */
    public val sections: List<WifSection>,
) {
    private val byName: Map<String, WifSection> = sections.associateBy { it.canonicalName }

    /** The section named [name] (any case), or `null`. */
    public fun section(name: String): WifSection? = byName[canonicalSectionName(name)]

    /** The section `[PRIVATE <sourceId> <sectionName>]`, or `null`. */
    public fun privateSection(sourceId: String, sectionName: String): WifSection? =
        section("${WifSection.PRIVATE} $sourceId $sectionName")

    /** Every `[PRIVATE ...]` section. */
    public val privateSections: List<WifSection> get() = sections.filter { it.isPrivate }

    /** Every private section written by [sourceId]. */
    public fun privateSections(sourceId: String): List<WifSection> {
        val id = sourceId.trim().uppercase()
        return sections.filter { it.sourceId == id }
    }

    public companion object {
        /** A file with no sections: the [WifDocument.file] of a document built in code. */
        public val EMPTY: WifFile = WifFile(emptyList())

        /** Splits [text] into sections. Diagnostics are dropped; use [WifReader] to keep them. */
        public fun parse(text: String): WifFile = WifParser.parse(text, Diagnostics())
    }
}

/**
 * Lexical rules:
 *  - `\r\n`, `\r` and `\n` are all line endings, mixed freely;
 *  - blank lines, and lines whose first non-blank character is `;`, are dropped;
 *  - a line that starts with `[` and contains `]` is a section header; text after `]` is ignored;
 *  - other lines split at the first `=` into key and value, both trimmed. Inline `;` comments are left
 *    on the value: WIF only allows them after numbers and booleans, so the typed accessors strip them.
 *  - lines before the first header are ignored.
 */
internal object WifParser {

    fun parse(text: String, diagnostics: Diagnostics): WifFile {
        val order = ArrayList<String>()
        val names = HashMap<String, String>()
        val bodies = HashMap<String, MutableList<WifLine>>()
        var current: MutableList<WifLine>? = null

        var lineNumber = 0
        for (rawLine in text.lineSequence()) {
            lineNumber++
            val line = rawLine.trim()
            if (line.isEmpty() || line[0] == ';') continue

            if (line[0] == '[') {
                val close = line.indexOf(']')
                if (close >= 0) {
                    val name = line.substring(1, close).trim()
                    val key = canonicalSectionName(name)
                    current = bodies[key]
                    if (current == null) {
                        current = ArrayList()
                        bodies[key] = current
                        names[key] = name
                        order += key
                    } else {
                        diagnostics.warn("Section appears more than once; bodies merged", key, lineNumber)
                    }
                    continue
                }
            }

            val body = current
            if (body == null) {
                diagnostics.warn("Text before the first section ignored", line = lineNumber)
                continue
            }
            val eq = line.indexOf('=')
            body += if (eq < 0) {
                WifLine(lineNumber, null, line)
            } else {
                WifLine(lineNumber, line.substring(0, eq).trim(), line.substring(eq + 1).trim())
            }
        }

        val sections = order.map { key ->
            val section = WifSection(names.getValue(key), bodies.getValue(key))
            reportDuplicateKeys(section, diagnostics)
            section
        }
        return WifFile(sections)
    }

    private fun reportDuplicateKeys(section: WifSection, diagnostics: Diagnostics) {
        val seen = HashSet<String>()
        for (line in section.lines) {
            val key = line.key?.lowercase() ?: continue
            val normalized = key.toIntOrNull()?.takeIf { it > 0 }?.toString() ?: key
            if (!seen.add(normalized)) {
                diagnostics.warn("Duplicate key '${line.key}'; the last one is used", section.canonicalName, line.lineNumber)
            }
        }
    }

    /** Like [String.lines] but also splits on a lone `\r` (old Mac files). */
    private fun String.lineSequence(): Sequence<String> = sequence {
        var start = 0
        var i = 0
        val s = this@lineSequence
        while (i < s.length) {
            val c = s[i]
            if (c == '\n' || c == '\r') {
                yield(s.substring(start, i))
                if (c == '\r' && i + 1 < s.length && s[i + 1] == '\n') i++
                start = i + 1
            }
            i++
        }
        if (start < s.length) yield(s.substring(start))
    }
}
