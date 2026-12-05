package de.fgchamburg.vodhelper.app

import de.fgchamburg.vodhelper.core.download.MediaProbe
import de.fgchamburg.vodhelper.core.tools.HostOs
import de.fgchamburg.vodhelper.core.tools.SystemProcessRunner
import de.fgchamburg.vodhelper.core.tools.ToolMessages
import de.fgchamburg.vodhelper.core.tools.ToolStatus
import de.fgchamburg.vodhelper.core.tools.VideoTool
import de.fgchamburg.vodhelper.core.tools.VideoToolsChecker
import de.fgchamburg.vodhelper.core.tools.VideoToolsLayout
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** Runs the real bundled tools from the build output. Skipped where nothing is bundled (e.g. Linux). */
class BundledVideoToolsTest {
    @Test
    fun `bundled tools run and report the pinned versions`() {
        val dir = System.getProperty("videotools.dir") ?: return
        val layout = VideoToolsLayout(Path.of(dir), HostOs.current()!!)

        val report = VideoToolsChecker(layout).check()

        val summary = ToolMessages.summaryLines(report).joinToString("\n")
        println(summary)
        val expected = mapOf(
            VideoTool.FFMPEG to System.getProperty("videotools.version.ffmpeg"),
            VideoTool.FFPROBE to System.getProperty("videotools.version.ffmpeg"),
            VideoTool.YT_DLP to System.getProperty("videotools.version.yt-dlp"),
            VideoTool.VLC to System.getProperty("videotools.version.vlc"),
        )
        for ((tool, version) in expected) {
            assertEquals(ToolStatus.Ready(version), report.statuses.getValue(tool), "${tool.label}:\n$summary")
        }
    }

    @Test
    fun `bundled ffprobe reads a generated video`() {
        val dir = System.getProperty("videotools.dir") ?: return
        val layout = VideoToolsLayout(Path.of(dir), HostOs.current()!!)
        val runner = SystemProcessRunner()
        val file = Files.createTempDirectory("bundled-ffprobe").resolve("fixture.mp4").toString()
        // mpeg4, not h264: the bundled ffmpeg may be built without libx264.
        val make = listOf(
            layout.executable(VideoTool.FFMPEG).toString(), "-v", "error", "-y",
            "-f", "lavfi", "-i", "testsrc=size=320x180:rate=30",
            "-f", "lavfi", "-i", "sine=frequency=440:sample_rate=48000",
            "-t", "3", "-c:v", "mpeg4", "-g", "30", "-c:a", "aac", "-ac", "2", file,
        )
        val made = runner.run(make, 60.seconds)
        assertEquals(0, made.exitCode, made.output)
        val ffprobe = layout.executable(VideoTool.FFPROBE).toString()

        val info = mutableListOf<String>()
        assertEquals(0, runner.stream(MediaProbe.infoCommand(ffprobe, file)) { info += it }, info.joinToString("\n"))
        val keyframes = mutableListOf<Long>()
        val keyframesCode = runner.stream(MediaProbe.keyframesCommand(ffprobe, file)) { line ->
            MediaProbe.keyframeMicros(line)?.let { keyframes += it }
        }

        val media = assertNotNull(MediaProbe.parseInfo(info.joinToString("\n")), info.joinToString("\n"))
        // AAC padding can make the file a little longer than 3 s.
        assertTrue(media.durationMillis in 2990..3100, "duration ${media.durationMillis}")
        val video = assertNotNull(media.video)
        assertEquals(320 to 180, video.width to video.height)
        assertEquals("30/1", video.frameRate)
        val audio = assertNotNull(media.audio)
        assertEquals(48000 to 2, audio.sampleRate to audio.channels)
        assertEquals(0, keyframesCode)
        assertEquals(listOf(0L, 1_000_000L, 2_000_000L), keyframes)
    }
}
