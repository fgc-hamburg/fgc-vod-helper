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
        val text = normalised(output)
        return outdatedSigns.any { it in text }
    }

    private val subscribersOnlySigns = listOf(
        "subscriber-only content",
        "vod_manifest_restricted",
        "unauthorized_entitlements",
    )

    /** True when Twitch only lets subscribers watch the VOD. */
    fun subscribersOnly(output: String): Boolean {
        val text = normalised(output)
        return subscribersOnlySigns.any { it in text }
    }

    private val doesNotExist = Regex("""video \S+ does not exist""")

    /** True when Twitch no longer has the VOD (expired or deleted). Check before [connectionLost]: a 404 playlist matches both. */
    fun unavailable(output: String): Boolean {
        val text = normalised(output)
        return doesNotExist.containsMatchIn(text) || "http error 404" in text || "http error 410" in text
    }

    private val connectionSigns = listOf(
        "unable to download video data",
        "unable to download webpage",
        "unable to download json",
        "unable to download m3u8",
        "connection reset",
        "connection refused",
        "connection aborted",
        "timed out",
        "temporary failure in name resolution",
        "name or service not known",
        "nodename nor servname",
        "getaddrinfo failed",
        "failed to resolve",
        "network is unreachable",
        "no route to host",
        "remote end closed connection",
        "giving up after",
    )

    /** True when the download failed because the connection to Twitch was lost. */
    fun connectionLost(output: String): Boolean {
        val text = normalised(output)
        return connectionSigns.any { it in text }
    }

    private val extractorPrefix = Regex("""^\[[^\]]+\]\s+[^:]+:\s+""")

    /** yt-dlp's last "ERROR:" line without the extractor, the "please report" request and the final period; null when there is none. */
    fun errorReason(output: String): String? {
        val line = output.lines().map { it.trim() }.lastOrNull { it.startsWith("ERROR:") } ?: return null
        val reason = line.removePrefix("ERROR:").trim().replace(extractorPrefix, "")
        return reason.substringBefore("; please report this issue").trimEnd('.', ' ')
    }

    private fun normalised(output: String) = output.lowercase().replace(Regex("""\s+"""), " ")
}
