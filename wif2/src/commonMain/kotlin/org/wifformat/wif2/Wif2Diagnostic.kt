package org.wifformat.wif2

/** A mistake in a draft. [Wif2.readDraft] does not look for these: see [diagnostics]. */
public data class Wif2Diagnostic(
    val severity: Severity,
    val message: String,
    /** Where it is in the draft, such as `weft.pieces[0].sections[1].colorOrder`. */
    val path: String,
) {
    public enum class Severity {
        /** The draft can be woven, but may not be what the designer meant. */
        WARNING,
        /** The draft cannot be woven as it is. */
        ERROR,
    }

    override fun toString(): String = "$severity: $message ($path)"
}

internal class Report {
    val list = ArrayList<Wif2Diagnostic>()
    fun error(path: String, message: String) { list += Wif2Diagnostic(Wif2Diagnostic.Severity.ERROR, message, path) }
    fun warn(path: String, message: String) { list += Wif2Diagnostic(Wif2Diagnostic.Severity.WARNING, message, path) }
}
