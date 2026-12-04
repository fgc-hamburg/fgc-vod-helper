package de.fgchamburg.vodhelper.core.tools

/** yt-dlp versions are dates with an optional fix number: 2026.10.26, 2026.10.26.1. */
object YtDlpVersions {
    /** Negative if [a] is older than [b], 0 if equal, positive if newer. Both must be yt-dlp versions. */
    fun compare(a: String, b: String): Int {
        val x = parts(a)
        val y = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val c = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        return 0
    }

    private fun parts(version: String): List<Int> {
        requireNotNull(ToolVersionParser.ytDlp(version)) { "Not a yt-dlp version: $version" }
        return version.split('.').map { it.toInt() }
    }
}
