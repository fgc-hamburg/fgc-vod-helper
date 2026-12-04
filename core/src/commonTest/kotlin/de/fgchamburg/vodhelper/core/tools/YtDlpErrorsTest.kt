package de.fgchamburg.vodhelper.core.tools

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class YtDlpErrorsTest {
    @Test
    fun `extractor breakage looks outdated`() {
        // yt-dlp appends "please report … Confirm you are on the latest version" to unexpected extractor errors.
        val outputs = listOf(
            "ERROR: [twitch:vod] 2345678901: Unable to extract video data; please report this issue on  " +
                "https://github.com/yt-dlp/yt-dlp/issues?q= , filling out the appropriate issue template. " +
                "Confirm you are on the latest version using  yt-dlp -U",
            "ERROR: [twitch:vod] v2345678901: Unable to download JSON metadata: HTTP Error 400: Bad Request " +
                "(caused by <HTTPError 400: Bad Request>); please report this issue on https://github.com/yt-dlp/yt-dlp/issues?q= ," +
                "\nfilling out the appropriate issue template. Confirm you are on the\nlatest version using yt-dlp -U",
            "ERROR: Unsupported URL: https://www.twitch.tv/videos/2345678901",
            "WARNING: [youtube] nsig extraction failed: You may experience throttling for some formats",
            "error: unable to extract access token",
        )
        outputs.forEach { assertTrue(YtDlpErrors.looksOutdated(it), it) }
    }

    @Test
    fun `other failures don't`() {
        val outputs = listOf(
            "ERROR: [twitch:vod] 2345678901: Unable to download JSON metadata: <urlopen error [Errno 8] " +
                "nodename nor servname provided, or not known> (caused by TransportError('<urlopen error [Errno 8]>'))",
            "ERROR: [twitch:vod] 2345678901: Video 2345678901 does not exist",
            "ERROR: [twitch:vod] 2345678901: This video is only available to subscribers",
            "ERROR: unable to write data: [Errno 28] No space left on device",
            "ERROR: Read timed out.",
            "",
        )
        outputs.forEach { assertFalse(YtDlpErrors.looksOutdated(it), it) }
    }
}
