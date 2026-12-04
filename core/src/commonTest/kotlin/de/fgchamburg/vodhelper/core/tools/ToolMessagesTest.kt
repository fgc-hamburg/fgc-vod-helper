package de.fgchamburg.vodhelper.core.tools

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ToolMessagesTest {
    @Test
    fun `describe ready shows the version`() {
        assertEquals("8.1.2", ToolMessages.describe(ToolStatus.Ready("8.1.2")))
    }

    @Test
    fun `describe missing`() {
        assertEquals("Missing. Reinstall the app to fix this.", ToolMessages.describe(ToolStatus.Missing("/x")))
    }

    @Test
    fun `describe broken`() {
        assertEquals(
            "Doesn't work (stopped with error code 1). Reinstall the app to fix this.",
            ToolMessages.describe(ToolStatus.Broken("stopped with error code 1")),
        )
    }

    @Test
    fun `stepBlocked missing`() {
        assertEquals(
            "Can't continue: ffmpeg is missing. Reinstall the app to fix this.",
            ToolMessages.stepBlocked(VideoTool.FFMPEG, ToolStatus.Missing("/x")),
        )
    }

    @Test
    fun `stepBlocked broken`() {
        assertEquals(
            "Can't continue: VLC engine doesn't work (x). Reinstall the app to fix this.",
            ToolMessages.stepBlocked(VideoTool.VLC, ToolStatus.Broken("x")),
        )
    }

    @Test
    fun `stepBlocked rejects ready tools`() {
        assertFailsWith<IllegalArgumentException> {
            ToolMessages.stepBlocked(VideoTool.FFMPEG, ToolStatus.Ready("8.1.2"))
        }
    }

    @Test
    fun `summaryLines lists tools in order`() {
        val report = VideoToolsReport(
            mapOf(
                VideoTool.VLC to ToolStatus.Broken("x"),
                VideoTool.YT_DLP to ToolStatus.Ready("2026.10.26"),
                VideoTool.FFPROBE to ToolStatus.Missing("/p"),
                VideoTool.FFMPEG to ToolStatus.Ready("8.1.2"),
            ),
        )
        assertEquals(
            listOf(
                "ffmpeg: 8.1.2",
                "ffprobe: Missing. Reinstall the app to fix this.",
                "yt-dlp: 2026.10.26",
                "VLC engine: Doesn't work (x). Reinstall the app to fix this.",
            ),
            ToolMessages.summaryLines(report),
        )
    }

    @Test
    fun `update results`() {
        assertEquals("yt-dlp is up to date (2026.10.26).", ToolMessages.updateResult(YtDlpUpdateResult.UpToDate("2026.10.26")))
        assertEquals(
            "Updated yt-dlp to 2026.11.23. Downloads use the new version now.",
            ToolMessages.updateResult(YtDlpUpdateResult.Updated("2026.11.23")),
        )
        assertEquals(
            "Couldn't update yt-dlp (the download was damaged). The current version still works.",
            ToolMessages.updateResult(YtDlpUpdateResult.Failed("the download was damaged")),
        )
        assertEquals(
            "Couldn't update yt-dlp (the download was damaged).",
            ToolMessages.updateResult(YtDlpUpdateResult.Failed("the download was damaged", previousStillWorks = false)),
        )
    }

    @Test
    fun `download failed suggests updating only for outdated errors`() {
        assertEquals(
            "Download failed: yt-dlp stopped with error code 1. This usually means yt-dlp is out of date. " +
                "Open Settings and click \"Check for update\", then try again.",
            ToolMessages.downloadFailed("yt-dlp stopped with error code 1", "ERROR: [twitch:vod] 1: Unable to extract video data"),
        )
        assertEquals(
            "Download failed: yt-dlp stopped with error code 1.",
            ToolMessages.downloadFailed("yt-dlp stopped with error code 1", "ERROR: Read timed out."),
        )
    }
}
