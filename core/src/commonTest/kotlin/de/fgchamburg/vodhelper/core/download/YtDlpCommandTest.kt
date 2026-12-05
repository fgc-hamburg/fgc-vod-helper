package de.fgchamburg.vodhelper.core.download

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class YtDlpCommandTest {
    private val command = YtDlpCommand.download("/tools/yt-dlp", "/tools", "/projects/Weekly 50%/vods", "2301")

    @Test
    fun `downloads the best quality into the project's vods folder and can continue`() {
        assertEquals(
            listOf(
                "/tools/yt-dlp", "--ignore-config", "--no-playlist", "--newline",
                "--progress-template", YtDlpProgress.TEMPLATE,
                "-f", "best", "--continue", "--abort-on-unavailable-fragments",
                "--fragment-retries", "10", "--retry-sleep", "fragment:exp=1:20",
                "--ffmpeg-location", "/tools",
                "-P", "/projects/Weekly 50%/vods", "-o", "2301.mp4",
                "https://www.twitch.tv/videos/2301",
            ),
            command,
        )
    }

    @Test
    fun `never turns off resuming`() {
        assertFalse("--no-part" in command)
        assertFalse("--no-continue" in command)
    }

    @Test
    fun `url and file name`() {
        assertEquals("https://www.twitch.tv/videos/2301", YtDlpCommand.url("2301"))
        assertEquals("2301.mp4", YtDlpCommand.fileName("2301"))
    }
}
