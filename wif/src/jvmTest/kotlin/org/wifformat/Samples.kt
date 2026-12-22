package org.wifformat

import java.io.File

/**
 * The sample drafts the corpus tests run over: the representative set in `src/jvmTest/resources/samples`
 * (see the README there), plus every `.wif` under the folder given with `-Pwif.corpus=<folder>`.
 */
internal object Samples {

    class Sample(val name: String, val bytes: ByteArray)

    private val bundledDir: File = File(checkNotNull(Samples::class.java.getResource("/samples")).toURI())

    val bundled: List<Sample> = wifFiles(bundledDir).map { Sample(it.name, it.readBytes()) }

    /** The extra folder, if one was given and exists. */
    val extraDir: File? = System.getProperty("wif.corpus")?.let(::File)?.takeIf { it.isDirectory }

    val all: List<Sample> = bundled + (extraDir?.let(::wifFiles).orEmpty().map { Sample(it.relativeTo(extraDir!!).path, it.readBytes()) })

    private fun wifFiles(dir: File): List<File> =
        dir.walkTopDown().filter { it.isFile && it.extension.equals("wif", true) }.sortedBy { it.path }.toList()
}
