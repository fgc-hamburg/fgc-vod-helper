package de.fgchamburg.vodhelper.core.download

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class YtDlpProgressTest {
    @Test
    fun `reads yt-dlp's numbers as whole numbers rounded down`() {
        assertEquals(
            DownloadProgress(52_428_800, 1_503_238_553, 12_582_912, 116),
            YtDlpProgress.parse("fgc-progress 52428800 NA 1503238553.6 12582912.5 116"),
        )
    }

    @Test
    fun `the real total is preferred over the estimate`() {
        assertEquals(100L, YtDlpProgress.parse("fgc-progress 50 100 200 NA NA")?.totalBytes)
    }

    @Test
    fun `unknown values are null`() {
        assertEquals(DownloadProgress(50, null, null, null), YtDlpProgress.parse("fgc-progress 50 NA NA NA NA"))
    }

    @Test
    fun `other lines are not progress`() {
        assertNull(YtDlpProgress.parse("[download] Destination: x"))
        assertNull(YtDlpProgress.parse("fgc-progress NA 100 NA NA NA"))
        assertNull(YtDlpProgress.parse(""))
    }

    @Test
    fun `a line with leading spaces still parses`() {
        assertEquals(DownloadProgress(5, 10, 2, 3), YtDlpProgress.parse("   fgc-progress 5 10 NA 2 3"))
    }

    @Test
    fun `fraction is capped at one and unknown without a total`() {
        assertEquals(0.5, DownloadProgress(50, 100, null, null).fraction)
        assertEquals(1.0, YtDlpProgress.parse("fgc-progress 150 NA 100.5 NA NA")?.fraction)
        assertNull(DownloadProgress(50, null, null, null).fraction)
    }
}
