package de.fgchamburg.vodhelper.core.download

/** [totalBytes], [bytesPerSecond], [secondsLeft] are null when yt-dlp doesn't know them. */
data class DownloadProgress(val downloadedBytes: Long, val totalBytes: Long?, val bytesPerSecond: Long?, val secondsLeft: Long?) {
    /** 0..1, or null when the total is unknown. Never above 1. */
    val fraction: Double?
        get() = totalBytes?.takeIf { it > 0 }?.let { minOf(1.0, downloadedBytes.toDouble() / it) }
}

/** yt-dlp's progress lines, printed in our own template so they're easy to read. */
object YtDlpProgress {
    const val PREFIX = "fgc-progress"
    const val TEMPLATE =
        "download:$PREFIX %(progress.downloaded_bytes)s %(progress.total_bytes)s %(progress.total_bytes_estimate)s %(progress.speed)s %(progress.eta)s"

    private val number = Regex("""(\d+)(\.\d*)?""")

    /** Null for any line that isn't one of ours. */
    fun parse(line: String): DownloadProgress? {
        val parts = line.trim().split(Regex("""\s+"""))
        if (parts.size != 6 || parts[0] != PREFIX) return null
        val downloaded = whole(parts[1]) ?: return null
        return DownloadProgress(
            downloadedBytes = downloaded,
            totalBytes = whole(parts[2]) ?: whole(parts[3]),
            bytesPerSecond = whole(parts[4]),
            secondsLeft = whole(parts[5]),
        )
    }

    /** "1503238553.6" → 1503238553, without floating point; null for "NA" or anything else. */
    private fun whole(text: String): Long? = number.matchEntire(text)?.groupValues?.get(1)?.toLongOrNull()
}
