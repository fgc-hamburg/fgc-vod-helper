package de.fgchamburg.vodhelper.core.tools

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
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

    @Test
    fun `a deleted or expired vod is unavailable`() {
        val output = "[twitch:vod] Extracting URL: https://www.twitch.tv/videos/2301\n" +
            "ERROR: [twitch:vod] v2301: Video 2301 does not exist\n"
        assertTrue(YtDlpErrors.unavailable(output))
        assertFalse(YtDlpErrors.subscribersOnly(output))
        assertFalse(YtDlpErrors.connectionLost(output))
        assertEquals("Video 2301 does not exist", YtDlpErrors.errorReason(output))
    }

    @Test
    fun `a missing playlist is unavailable`() {
        // Also matches connectionLost ("unable to download m3u8"); callers check unavailable first.
        val output = "ERROR: [twitch:vod] v2301: Unable to download m3u8 information: HTTP Error 404: Not Found"
        assertTrue(YtDlpErrors.unavailable(output))
        assertTrue(YtDlpErrors.unavailable("ERROR: unable to download video data: HTTP Error 410: Gone"))
    }

    @Test
    fun `a subscriber-only vod`() {
        val output = "ERROR: [twitch:vod] v2301: You must be logged into an account that has access to this " +
            "subscriber-only content. Use --cookies-from-browser or --cookies for the authentication. " +
            "See  https://github.com/yt-dlp/yt-dlp/wiki/FAQ#how-do-i-pass-cookies-to-yt-dlp  for how to manually pass cookies"
        assertTrue(YtDlpErrors.subscribersOnly(output))
        assertFalse(YtDlpErrors.unavailable(output))
        assertTrue(YtDlpErrors.subscribersOnly("ERROR: [twitch:vod] v2301: VOD_MANIFEST_RESTRICTED"))
        assertTrue(YtDlpErrors.subscribersOnly("error: unauthorized_entitlements"))
    }

    @Test
    fun `a lost connection`() {
        val output = "ERROR: unable to download video data: <urlopen error [Errno 8] nodename nor servname provided, or not known>"
        assertTrue(YtDlpErrors.connectionLost(output))
        assertFalse(YtDlpErrors.unavailable(output))
        assertFalse(YtDlpErrors.subscribersOnly(output))
        listOf(
            "ERROR: Read   timed\nout.",
            "ERROR: [Errno 104] Connection reset by peer",
            "ERROR: [Errno -3] Temporary failure in name resolution",
            "ERROR: Giving up after 10 retries",
        ).forEach { assertTrue(YtDlpErrors.connectionLost(it), it) }
    }

    @Test
    fun `a missing fragment is none of them`() {
        val output = "ERROR: fragment 12 not found, unable to continue"
        assertFalse(YtDlpErrors.unavailable(output))
        assertFalse(YtDlpErrors.subscribersOnly(output))
        assertFalse(YtDlpErrors.connectionLost(output))
        assertEquals("fragment 12 not found, unable to continue", YtDlpErrors.errorReason(output))
    }

    @Test
    fun `a fragment that 404s on every retry is a missing fragment, not an expired vod`() {
        val retries = (1..10).joinToString("\n") {
            "[download] Got error: HTTP Error 404: Not Found. Retrying fragment 12 ($it/10)..."
        }
        val output = "[twitch:vod] Extracting URL: https://www.twitch.tv/videos/2301\n" +
            "[download] Destination: vods/2301.mp4\n" +
            retries + "\n" +
            "ERROR: fragment 12 not found, unable to continue\n"
        assertFalse(YtDlpErrors.unavailable(output))
        assertFalse(YtDlpErrors.connectionLost(output))
        assertFalse(YtDlpErrors.subscribersOnly(output))
        assertEquals("fragment 12 not found, unable to continue", YtDlpErrors.errorReason(output))
    }

    @Test
    fun `a 404 outside an error line doesn't count`() {
        assertFalse(YtDlpErrors.unavailable("[download] Got error: HTTP Error 404: Not Found. Retrying (1/10)...\n[download] 100%"))
        assertFalse(YtDlpErrors.unavailable("WARNING: [twitch:vod] Video 2301 does not exist"))
    }

    @Test
    fun `the reason drops the extractor and the report request`() {
        val output = "ERROR: [twitch:vod] v2301: Unable to extract foo; please report this issue on  " +
            "https://github.com/yt-dlp/yt-dlp/issues?q= , filling out the appropriate issue template. " +
            "Confirm you are on the latest version using  yt-dlp -U"
        assertEquals("Unable to extract foo", YtDlpErrors.errorReason(output))
        assertTrue(YtDlpErrors.looksOutdated(output))
    }

    @Test
    fun `the reason comes from the last error line`() {
        val output = "ERROR: first problem\nWARNING: something\nERROR: second problem. \n[download] done"
        assertEquals("second problem", YtDlpErrors.errorReason(output))
        assertNull(YtDlpErrors.errorReason("WARNING: only a warning\n[download] 100%"))
        assertNull(YtDlpErrors.errorReason(""))
    }
}
