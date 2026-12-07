package de.fgchamburg.vodhelper.app

import de.fgchamburg.vodhelper.core.description.DescriptionBuilder
import de.fgchamburg.vodhelper.core.download.KeyframeCache
import de.fgchamburg.vodhelper.core.download.MediaProbe
import de.fgchamburg.vodhelper.core.export.ExportProgress
import de.fgchamburg.vodhelper.core.export.ExportRequest
import de.fgchamburg.vodhelper.core.export.ExportResult
import de.fgchamburg.vodhelper.core.export.ExportTools
import de.fgchamburg.vodhelper.core.export.FfmpegVideoExport
import de.fgchamburg.vodhelper.core.project.DownloadState
import de.fgchamburg.vodhelper.core.project.Match
import de.fgchamburg.vodhelper.core.project.MediaInfo
import de.fgchamburg.vodhelper.core.project.Project
import de.fgchamburg.vodhelper.core.project.Vod
import de.fgchamburg.vodhelper.core.project.VodPosition
import de.fgchamburg.vodhelper.core.tools.HostOs
import de.fgchamburg.vodhelper.core.tools.SystemProcessRunner
import de.fgchamburg.vodhelper.core.tools.VideoTool
import de.fgchamburg.vodhelper.core.tools.VideoToolsLayout
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * Exports generated VODs with the real bundled ffmpeg. Skipped where nothing is bundled (e.g. Linux).
 * Runs in `bundledToolsTest` (part of `make check`) on the macOS and Windows CI runners.
 */
class BundledExportTest {
    private val dir: String? = System.getProperty("videotools.dir")
    private val runner = SystemProcessRunner()

    private fun layout() = VideoToolsLayout(Path.of(dir!!), HostOs.current()!!)

    private fun tools() = layout().let { ExportTools(it.executable(VideoTool.FFMPEG).toString(), it.executable(VideoTool.FFPROBE).toString()) }

    /**
     * A 12 s VOD in the project: H.264 (OpenH264, as the bundled ffmpeg has no x264) with a keyframe every 2 s,
     * AAC audio; its settings and keyframes recorded as a download would.
     */
    private fun vod(project: Path, id: String, size: String, sampleRate: Int, channels: Int, audioSeconds: String = "12"): Vod {
        val file = Files.createDirectories(project.resolve("vods")).resolve("$id.mp4")
        val made = runner.run(
            listOf(
                tools().ffmpeg, "-v", "error", "-y",
                "-f", "lavfi", "-t", "12", "-i", "testsrc=size=$size:rate=30",
                "-f", "lavfi", "-t", audioSeconds, "-i", "sine=frequency=440:sample_rate=$sampleRate",
                "-c:v", "libopenh264", "-g", "60", "-c:a", "aac", "-ac", "$channels", file.toString(),
            ),
            60.seconds,
        )
        assertEquals(0, made.exitCode, made.output)
        val info = runner.run(MediaProbe.infoCommand(tools().ffprobe, file.toString()), 60.seconds)
        val media: MediaInfo = assertNotNull(MediaProbe.parseInfo(info.output), info.output)
        val keyframes = assertNotNull(KeyframeCache.probe(tools().ffprobe, file, runner))
        KeyframeCache.write(project, id, keyframes)
        return Vod(id, "VOD $id", "2026-11-14T13:00:05Z", media.durationMillis, localFile = "vods/$id.mp4", download = DownloadState.DONE, media = media)
    }

    private fun match(vod: String, start: Long, end: Long) = Match(VodPosition(vod, start), VodPosition(vod, end))

    private fun sha256(file: String) = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(Path.of(file))).joinToString("") { "%02x".format(it) }

    /** Frames of the video stream, counted by decoding, and its width. */
    private fun frames(file: String): Pair<Int, Int> {
        val out = runner.run(
            listOf(tools().ffprobe, "-v", "error", "-select_streams", "v:0", "-count_frames", "-show_entries", "stream=nb_read_frames,width", "-of", "csv=p=0", file),
            60.seconds,
        )
        val (width, count) = out.output.trim().split(',')
        return count.toInt() to width.toInt()
    }

    /** The video and audio streams' lengths in ms. */
    private fun streamLengths(file: String): Pair<Long, Long> {
        val out = runner.run(listOf(tools().ffprobe, "-v", "error", "-show_entries", "stream=codec_type,duration", "-of", "csv=p=0", file), 60.seconds)
        val byType = out.output.lines().filter { it.isNotBlank() }.associate { line -> line.split(',').let { it[0] to MediaProbe.micros(it[1])!! / 1000 } }
        return byType.getValue("video") to byType.getValue("audio")
    }

    private fun decodesCleanly(file: String) {
        val out = runner.run(listOf(tools().ffmpeg, "-v", "error", "-i", file, "-f", "null", "-"), 60.seconds)
        assertEquals(0, out.exitCode, out.output)
        assertEquals("", out.output.trim())
    }

    private fun export(project: Path, p: Project, onProgress: (ExportProgress) -> Unit = {}): ExportResult.Done {
        val out = Files.createTempDirectory("bundled-export-out")
        val result = FfmpegVideoExport(::tools, runner).export(ExportRequest(project.toString(), p, out.toString()), onProgress)
        return assertIs<ExportResult.Done>(result)
    }

    @Test
    fun `exports only the matches, the same bytes every time`() {
        dir ?: return
        val project = Files.createTempDirectory("bundled-export")
        val a = vod(project, "a", "320x180", 48000, 2)
        val p = Project(
            name = "Weekly 12",
            vods = listOf(a),
            matches = listOf(match("a", 2_000, 6_000), match("a", 8_000, a.lengthMillis)),
            descriptionHeader = "Hamburg Weekly #12",
        )

        val first = export(project, p)
        val second = export(project, p)

        // 4 s and the rest of the VOD (keyframe at 8 s to its end at 12 s) at 30 frames per second.
        assertEquals(240 to 320, frames(first.video))
        decodesCleanly(first.video)
        assertTrue(first.lengthMillis in 7_950..8_100, "length ${first.lengthMillis}")
        assertEquals(DescriptionBuilder.build(p).text, Files.readString(Path.of(first.description)))
        assertEquals("Weekly 12.mp4", Path.of(first.video).name)
        assertEquals(emptyList(), first.reencodedVods)
        assertEquals(sha256(first.video), sha256(second.video))
        assertEquals(sha256(first.description), sha256(second.description))
        // Only the two finished files; no pieces left in the project.
        assertEquals(listOf("Weekly 12-description.txt", "Weekly 12.mp4"), Path.of(first.video).parent.listDirectoryEntries().map { it.name }.sorted())
        assertEquals(listOf("a.keyframes.txt"), project.resolve("cache").listDirectoryEntries().map { it.name })
    }

    @Test
    fun `a vod with other settings is re-encoded to match, the same bytes every time`() {
        dir ?: return
        val project = Files.createTempDirectory("bundled-export-mixed")
        val a = vod(project, "a", "320x180", 48000, 2)
        val b = vod(project, "b", "640x360", 44100, 1)
        val p = Project(
            name = "Mixed",
            vods = listOf(a, b),
            matches = listOf(match("a", 2_000, 6_000), match("b", 4_000, 8_000), match("a", 8_000, 10_000)),
        )

        val first = export(project, p)
        val second = export(project, p)

        assertEquals(listOf("b"), first.reencodedVods)
        assertEquals(300 to 320, frames(first.video))
        decodesCleanly(first.video)
        assertTrue(first.lengthMillis in 9_950..10_100, "length ${first.lengthMillis}")
        assertEquals(sha256(first.video), sha256(second.video))
    }

    @Test
    fun `cancelling leaves nothing behind`() {
        dir ?: return
        val project = Files.createTempDirectory("bundled-export-cancel")
        val a = vod(project, "a", "320x180", 48000, 2)
        val p = Project(name = "Cancel", vods = listOf(a), matches = listOf(match("a", 2_000, 6_000), match("a", 8_000, 10_000)))
        val out = Files.createTempDirectory("bundled-export-cancel-out")

        // Cancel as the join starts: the pieces exist and the video is being written.
        assertFailsWith<InterruptedException> {
            FfmpegVideoExport(::tools, runner).export(ExportRequest(project.toString(), p, out.toString())) {
                if (it is ExportProgress.Joining) Thread.currentThread().interrupt()
            }
        }
        Thread.interrupted()

        assertEquals(emptyList(), out.listDirectoryEntries())
        assertEquals(listOf("a.keyframes.txt"), project.resolve("cache").listDirectoryEntries().map { it.name })
    }

    @Test
    fun `sound stays with the picture after a match that runs to the end of a vod`() {
        dir ?: return
        val project = Files.createTempDirectory("bundled-export-to-end")
        // The sound runs 300 ms past the picture, as when a stream is cut off.
        val a = vod(project, "a", "320x180", 48000, 2, audioSeconds = "12.3")
        val b = vod(project, "b", "320x180", 48000, 2)
        val p = Project(name = "To end", vods = listOf(a, b), matches = listOf(match("a", 8_000, a.lengthMillis), match("b", 2_000, 6_000)))

        val done = export(project, p)

        assertEquals(240 to 320, frames(done.video))
        // Had the first match taken all its sound, every later match's sound would start 300 ms late.
        val (video, audio) = streamLengths(done.video)
        assertTrue(kotlin.math.abs(audio - video) <= 30, "video $video ms, audio $audio ms")
    }
}
