package org.wifformat

/**
 * Something the reader noticed and worked around. Reading never fails on bad content — real WIF files
 * are often slightly malformed — so problems are reported here instead of thrown.
 */
public data class WifDiagnostic(
    val severity: Severity,
    val message: String,
    /** Canonical name of the section involved, if any. */
    val section: String? = null,
    /** 1-based line number, if known. */
    val lineNumber: Int? = null,
) {
    public enum class Severity {
        /** Legal but noteworthy, e.g. obsolete content. */
        INFO,
        /** Malformed content that was skipped or defaulted. */
        WARNING,
        /** A registered extension failed. */
        ERROR,
    }

    override fun toString(): String = buildString {
        append(severity).append(": ").append(message)
        if (section != null) append(" [").append(section).append(']')
        if (lineNumber != null) append(" (line ").append(lineNumber).append(')')
    }
}

internal class Diagnostics {
    val list = ArrayList<WifDiagnostic>()

    fun warn(message: String, section: String? = null, line: Int? = null) {
        list += WifDiagnostic(WifDiagnostic.Severity.WARNING, message, section, line)
    }

    fun info(message: String, section: String? = null, line: Int? = null) {
        list += WifDiagnostic(WifDiagnostic.Severity.INFO, message, section, line)
    }

    fun error(message: String, section: String? = null, line: Int? = null) {
        list += WifDiagnostic(WifDiagnostic.Severity.ERROR, message, section, line)
    }
}
