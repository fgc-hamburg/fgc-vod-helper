package de.fgchamburg.vodhelper.core.tools

/** Reads a `SHA2-256SUMS` file (`<hex>  <file name>` per line, as `sha256sum` writes it). */
object Sha256Sums {
    private val line = Regex("""^([0-9a-fA-F]{64}) [ *](.+)$""")

    /** File name to lowercase hex checksum. Lines that aren't checksums are ignored. */
    fun parse(text: String): Map<String, String> =
        text.lineSequence()
            .mapNotNull { line.matchEntire(it.trimEnd()) }
            .associate { it.groupValues[2] to it.groupValues[1].lowercase() }
}
