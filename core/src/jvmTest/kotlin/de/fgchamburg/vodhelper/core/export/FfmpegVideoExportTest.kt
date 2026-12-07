package de.fgchamburg.vodhelper.core.export

import de.fgchamburg.vodhelper.core.description.DescriptionBuilder
import de.fgchamburg.vodhelper.core.download.KeyframeCache
import de.fgchamburg.vodhelper.core.download.MediaProbe
import de.fgchamburg.vodhelper.core.project.AudioSettings
import de.fgchamburg.vodhelper.core.project.DownloadState
import de.fgchamburg.vodhelper.core.project.Match
import de.fgchamburg.vodhelper.core.project.MediaInfo
import de.fgchamburg.vodhelper.core.project.Project
import de.fgchamburg.vodhelper.core.project.VideoSettings
import de.fgchamburg.vodhelper.core.project.Vod
import de.fgchamburg.vodhelper.core.project.VodPosition
import de.fgchamburg.vodhelper.core.tools.ProcessResult
import de.fgchamburg.vodhelper.core.tools.ProcessRunner
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration

class FfmpegVideoExportTest {
    private val projectFolder: Path = Files.createTempDirectory("export-project")
    private val outputFolder: Path = Files.createTempDirectory("export-output")
    private val tools = ExportTools("/tools/ffmpeg", "/tools/ffprobe")
    private val media = MediaInfo(60_000, VideoSettings("h264", 320, 180, "30/1", "yuv420p"), AudioSettings("aac", 48000, 2))

    private val project = Project(
        name = "Weekly 12",
        vods = listOf(Vod("a", "A", "2026-11-14T13:00:05Z", 60_000, localFile = "vods/a.mp4", download = DownloadState.DONE, media = media)),
        matches = listOf(
            Match(VodPosition("a", 2_021), VodPosition("a", 6_021)),
            Match(VodPosition("a", 10_021), VodPosition("a", 14_021)),
        ),
        descriptionHeader = "Hamburg Weekly #12",
        exportTitle = "Weekly: 12",
    )

    init {
        // Keyframes every 2 s, 21 ms after the second; cached, so no ffprobe call for them.
        KeyframeCache.write(projectFolder, "a", (0 until 30L).map { it * 2_000_000 + 21_000 })
    }

    /** Answers like ffmpeg and ffprobe: writes each output file and reports progress. */
    private inner class FakeRunner : ProcessRunner {
        val commands: MutableList<List<String>> = CopyOnWriteArrayList()
        var lengthSeconds = "8.000000"
        var pieceSeconds = "9.966667"
        var failOn: String? = null
        var interruptOn: String? = null

        override fun run(command: List<String>, timeout: Duration): ProcessResult = error("the exporter only streams")

        private fun ffprobe(command: List<String>, onLine: (String) -> Unit): Int {
            when {
                "-read_intervals" in command -> {
                    // dts of the packet before the end keyframe and of the keyframe: 67 ms before its pts.
                    val end = MediaProbe.micros(command[command.indexOf("-read_intervals") + 1].substringAfter('%'))!! - 1_000_000
                    onLine("${ExportCommands.seconds(end - 33_333)},${ExportCommands.seconds(end - 100_000)}")
                    onLine("${ExportCommands.seconds(end)},${ExportCommands.seconds(end - 66_667)}")
                }
                "stream=duration" in command -> onLine(pieceSeconds)
                else -> onLine("""{"streams": [], "format": {"duration": "$lengthSeconds"}}""")
            }
            return 0
        }

        override fun stream(command: List<String>, onLine: (String) -> Unit): Int {
            commands += command
            if (command[0] == tools.ffprobe) return ffprobe(command, onLine)
            val out = Path.of(command.last())
            if (interruptOn != null && out.name.endsWith(interruptOn!!)) {
                Files.writeString(out, "half")
                throw InterruptedException()
            }
            onLine("out_time_us=1000000")
            onLine("progress=continue")
            if (failOn != null && out.name.endsWith(failOn!!)) {
                Files.writeString(out, "half")
                onLine("Error while decoding")
                return 1
            }
            out.writeText("data ${out.name}")
            return 0
        }
    }

    private fun request(p: Project = project) = ExportRequest(projectFolder.toString(), p, outputFolder.toString())

    private fun leftovers(): List<String> =
        outputFolder.listDirectoryEntries().map { it.name } + projectFolder.resolve("cache").listDirectoryEntries().map { it.name }.filter { it != "a.keyframes.txt" }

    @Test
    fun `writes the video and the description under the title`() {
        val runner = FakeRunner()
        val result = FfmpegVideoExport({ tools }, runner).export(request()) {}
        val done = assertIs<ExportResult.Done>(result)
        // ":" isn't allowed in Windows file names.
        assertEquals(outputFolder.resolve("Weekly- 12.mp4").toString(), done.video)
        assertEquals(outputFolder.resolve("Weekly- 12-description.txt").toString(), done.description)
        assertEquals("data .Weekly- 12.mp4.part", Path.of(done.video).readText())
        assertEquals(DescriptionBuilder.build(project).text, Path.of(done.description).readText())
        assertEquals(8_000, done.lengthMillis)
        assertEquals(2, done.matches)
        assertEquals(listOf("Weekly- 12-description.txt", "Weekly- 12.mp4"), outputFolder.listDirectoryEntries().map { it.name }.sorted())
        assertEquals(emptyList(), leftovers().filter { it.startsWith(".") || it == FfmpegVideoExport.WORK_FOLDER })
    }

    @Test
    fun `cuts each match at its keyframes, in order, then joins them`() {
        val runner = FakeRunner()
        FfmpegVideoExport({ tools }, runner).export(request()) {}
        val video = projectFolder.resolve("vods/a.mp4").toString()
        val work = projectFolder.resolve("cache").resolve(FfmpegVideoExport.WORK_FOLDER)
        val target = media.audio!!
        assertEquals(
            listOf(
                ExportCommands.endPackets(tools.ffprobe, video, 6_021_000),
                ExportCommands.videoCopy(tools.ffmpeg, video, 2_021_000, 6_021_000 - 66_667 - 16_667, work.resolve("001.ts").toString()),
                ExportCommands.audio(tools.ffmpeg, video, 2_021_000, 6_021_000, target, work.resolve("001.flac").toString()),
                ExportCommands.endPackets(tools.ffprobe, video, 14_021_000),
                ExportCommands.videoCopy(tools.ffmpeg, video, 10_021_000, 14_021_000 - 66_667 - 16_667, work.resolve("002.ts").toString()),
                ExportCommands.audio(tools.ffmpeg, video, 10_021_000, 14_021_000, target, work.resolve("002.flac").toString()),
                ExportCommands.join(tools.ffmpeg, work.resolve("video.txt").toString(), work.resolve("audio.txt").toString(), target, outputFolder.resolve(".Weekly- 12.mp4.part").toString()),
                MediaProbe.infoCommand(tools.ffprobe, outputFolder.resolve(".Weekly- 12.mp4.part").toString()),
            ),
            runner.commands,
        )
    }

    @Test
    fun `progress runs from cutting through joining to checking`() {
        val seen = mutableListOf<ExportProgress>()
        FfmpegVideoExport({ tools }, FakeRunner()).export(request()) { seen += it }
        assertTrue(seen.zipWithNext().all { (a, b) -> b.overall >= a.overall }, seen.toString())
        assertEquals(listOf(1, 2), seen.filterIsInstance<ExportProgress.Cutting>().map { it.index }.distinct())
        assertTrue(seen.any { it is ExportProgress.Joining })
        assertEquals(ExportProgress.Preparing, seen.first())
        assertEquals(ExportProgress.Checking, seen.last())
    }

    @Test
    fun `a failing step keeps nothing`() {
        for (step in listOf("002.ts", "001.flac", ".part")) {
            val runner = FakeRunner().apply { failOn = step }
            val result = FfmpegVideoExport({ tools }, runner).export(request()) {}
            val failed = assertIs<ExportResult.Failed>(result, step)
            assertTrue("Error while decoding" in failed.message, failed.message)
            assertEquals(emptyList(), leftovers(), step)
        }
    }

    @Test
    fun `a video of the wrong length is not kept`() {
        val runner = FakeRunner().apply { lengthSeconds = "7.500000" }
        val result = FfmpegVideoExport({ tools }, runner).export(request()) {}
        assertEquals(ExportResult.Failed(ExportMessages.wrongLength(7_500, 8_000)), result)
        assertEquals(emptyList(), leftovers())
    }

    @Test
    fun `cancelling keeps nothing and keeps an earlier export`() {
        outputFolder.resolve("Weekly- 12.mp4").writeText("earlier")
        val runner = FakeRunner().apply { interruptOn = ".part" }
        assertFailsWith<InterruptedException> { FfmpegVideoExport({ tools }, runner).export(request()) {} }
        assertEquals(listOf("Weekly- 12.mp4"), leftovers())
        assertEquals("earlier", outputFolder.resolve("Weekly- 12.mp4").readText())
    }

    @Test
    fun `a project that can't be planned says why and runs nothing`() {
        val runner = FakeRunner()
        val result = FfmpegVideoExport({ tools }, runner).export(request(project.copy(matches = emptyList()))) {}
        assertEquals(ExportResult.Failed(ExportMessages.NOTHING_TO_EXPORT), result)
        assertEquals(emptyList(), runner.commands)
    }

    @Test
    fun `missing tools say so`() {
        val result = FfmpegVideoExport({ null }, FakeRunner()).export(request()) {}
        assertIs<ExportResult.Failed>(result)
        assertFalse(outputFolder.resolve("Weekly- 12.mp4").exists())
    }

    @Test
    fun `a match to the end of a vod cuts its sound to its picture's length`() {
        val runner = FakeRunner().apply { lengthSeconds = "9.966667" }
        val toEnd = project.copy(matches = listOf(Match(VodPosition("a", 50_021), VodPosition("a", 60_000))))
        val result = FfmpegVideoExport({ tools }, runner).export(request(toEnd)) {}
        assertIs<ExportResult.Done>(result)
        val video = projectFolder.resolve("vods/a.mp4").toString()
        val work = projectFolder.resolve("cache").resolve(FfmpegVideoExport.WORK_FOLDER)
        assertEquals(
            listOf(
                ExportCommands.videoCopy(tools.ffmpeg, video, 50_021_000, null, work.resolve("001.ts").toString()),
                ExportCommands.pieceLength(tools.ffprobe, work.resolve("001.ts").toString()),
                ExportCommands.audio(tools.ffmpeg, video, 50_021_000, 50_021_000 + 9_966_667, media.audio!!, work.resolve("001.flac").toString()),
            ),
            runner.commands.take(3),
        )
    }

    @Test
    fun `an output folder inside the work folder is refused`() {
        val inside = projectFolder.resolve("cache").resolve(FfmpegVideoExport.WORK_FOLDER).resolve("out")
        val result = FfmpegVideoExport({ tools }, FakeRunner()).export(ExportRequest(projectFolder.toString(), project, inside.toString())) {}
        assertEquals(ExportResult.Failed(ExportMessages.failed(ExportMessages.INSIDE_PROJECT_CACHE)), result)
    }
}
