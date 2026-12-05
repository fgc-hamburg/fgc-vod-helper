package de.fgchamburg.vodhelper.core.download

import de.fgchamburg.vodhelper.core.project.AudioSettings
import de.fgchamburg.vodhelper.core.project.MediaInfo
import de.fgchamburg.vodhelper.core.project.VideoSettings
import kotlin.test.Test
import kotlin.test.assertEquals

class DownloadMessagesTest {
    @Test
    fun `sizes switch to GB at one billion bytes and round down`() {
        assertEquals("0.0 MB", DownloadMessages.size(0))
        assertEquals("812.4 MB", DownloadMessages.size(812_499_999))
        assertEquals("999.9 MB", DownloadMessages.size(999_999_999))
        assertEquals("1.0 GB", DownloadMessages.size(1_000_000_000))
        assertEquals("2.9 GB", DownloadMessages.size(2_999_999_999))
        assertEquals("150.0 GB", DownloadMessages.size(150_000_000_000))
    }

    @Test
    fun `speed is a size per second`() {
        assertEquals("12.5 MB/s", DownloadMessages.speed(12_582_912))
        assertEquals("1.0 GB/s", DownloadMessages.speed(1_000_000_000))
    }

    @Test
    fun `time left`() {
        assertEquals("Less than a minute left", DownloadMessages.timeLeft(0))
        assertEquals("Less than a minute left", DownloadMessages.timeLeft(59))
        assertEquals("About 1 min left", DownloadMessages.timeLeft(60))
        assertEquals("About 59 min left", DownloadMessages.timeLeft(3_599))
        assertEquals("About 1 h 0 min left", DownloadMessages.timeLeft(3_600))
        assertEquals("About 2 h 5 min left", DownloadMessages.timeLeft(7_500))
    }

    @Test
    fun `progress text`() {
        assertEquals(
            "42% · 1.2 GB of 2.9 GB · 12.5 MB/s · About 5 min left",
            DownloadMessages.progress(DownloadProgress(1_239_000_000, 2_950_000_000, 12_582_912, 300)),
        )
        assertEquals(
            "41% · 1.2 GB of 2.9 GB",
            DownloadMessages.progress(DownloadProgress(1_238_999_999, 2_950_000_000, null, null)),
        )
        assertEquals("1.2 GB", DownloadMessages.progress(DownloadProgress(1_200_000_000, null, null, null)))
        assertEquals(
            "0% · 0.0 MB of 2.9 GB · Less than a minute left",
            DownloadMessages.progress(DownloadProgress(0, 2_900_000_000, null, 59)),
        )
        assertEquals(
            "100% · 3.1 GB of 3.0 GB · 1.0 MB/s",
            DownloadMessages.progress(DownloadProgress(3_100_000_000, 3_000_000_000, 1_000_000, null)),
        )
    }

    @Test
    fun `downloaded text shows length and picture`() {
        val video = VideoSettings("h264", 1920, 1080, "60/1", "yuv420p")
        val audio = AudioSettings("aac", 48_000, 2)
        assertEquals("Downloaded · 2:32:11 · 1920×1080, 60 fps", DownloadMessages.downloaded(MediaInfo(9_131_000, video, audio)))
        assertEquals(
            "Downloaded · 45:10 · 1280×720, 29.97 fps",
            DownloadMessages.downloaded(MediaInfo(2_710_000, video.copy(width = 1280, height = 720, frameRate = "30000/1001"))),
        )
        assertEquals("Downloaded · 2:32:11", DownloadMessages.downloaded(MediaInfo(9_131_000, null, audio)))
        assertEquals("Downloaded", DownloadMessages.downloaded(null))
    }

    @Test
    fun `disk warning and failure`() {
        assertEquals(
            "These downloads need about 14.0 GB, but only 0.5 GB is free on this disk. Free up space or download fewer VODs.",
            DownloadMessages.diskWarning(DiskCheck.NotEnough(14_000_000_000, 512_000_000)),
        )
        assertEquals("Download failed: disk full.", DownloadMessages.failed("disk full"))
    }
}
