package de.fgchamburg.vodhelper.core.tools

/** Reads yt-dlp's error output. */
object YtDlpErrors {
    // yt-dlp adds "please report this issue … Confirm you are on the latest version" to unexpected
    // extractor errors (the site changed), never to network errors. The others are typical breakage lines.
    private val outdatedSigns = listOf(
        "confirm you are on the latest version",
        "please report this issue on",
        "unable to extract",
        "unsupported url",
        "nsig extraction failed",
    )

    /** True when a failed download looks like yt-dlp no longer understands the site, so updating it may help. */
    fun looksOutdated(output: String): Boolean {
        val text = output.lowercase().replace(Regex("""\s+"""), " ")
        return outdatedSigns.any { it in text }
    }
}
