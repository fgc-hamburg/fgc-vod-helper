package de.fgchamburg.vodhelper.core.download

import de.fgchamburg.vodhelper.core.project.AudioSettings
import de.fgchamburg.vodhelper.core.project.MediaInfo
import de.fgchamburg.vodhelper.core.project.VideoSettings
import de.fgchamburg.vodhelper.core.project.Vod
import de.fgchamburg.vodhelper.core.tools.ProcessResult
import de.fgchamburg.vodhelper.core.tools.ProcessRunner
import de.fgchamburg.vodhelper.core.tools.ToolMessages
import de.fgchamburg.vodhelper.core.tools.ToolStatus
import de.fgchamburg.vodhelper.core.tools.VideoTool
import de.fgchamburg.vodhelper.core.tools.YtDlpGate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.coroutines.cancellation.CancellationException
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration

class YtDlpVodFetcherTest {
    private val project: Path = Files.createTempDirectory("vod-fetcher")
    private val folder = project.toString()
    private val vod = Vod("2301", "Finals", "2026-11-14T13:00:05Z", 2_900)
    private val tools = DownloadTools(ytDlp = "/tools/yt-dlp", ffmpegDir = "/tools/ffmpeg", ffprobe = "/tools/ffmpeg/ffprobe")
    private val gate = YtDlpGate()

    // ffprobe 7.1 on a 3 s testsrc 320×180 30 fps + sine 48 kHz stereo AAC fixture (see MediaProbeTest).
    private val infoOutput = """
        {
            "programs": [

            ],
            "stream_groups": [

            ],
            "streams": [
                { "index": 0, "codec_name": "h264", "codec_type": "video", "width": 320, "height": 180, "pix_fmt": "yuv420p", "r_frame_rate": "30/1" },
                { "index": 1, "codec_name": "aac", "codec_type": "audio", "sample_rate": "48000", "channels": 2, "r_frame_rate": "0/0" }
            ],
            "format": { "duration": "3.000000" }
        }
    """.trimIndent().lines()
    private val keyframeOutput = listOf("0.000000,K__", "0.133333,___", "0.066667,___", "1.000000,K__", "1.133333,___", "2.000000,K__", "2.066667,___")
    private val media = MediaInfo(3000, VideoSettings("h264", 320, 180, "30/1", "yuv420p"), AudioSettings("aac", 48000, 2))

    /** Answers like the real programs, chosen by the program path. Every call is logged in [calls]. */
    private inner class FakeRunner : ProcessRunner {
        val calls: MutableList<String> = CopyOnWriteArrayList()
        val commands: MutableList<List<String>> = CopyOnWriteArrayList()

        /** The fake yt-dlp. By default it prints progress and saves the video. */
        var ytDlp: (onLine: (String) -> Unit) -> Int = { onLine ->
            onLine("[twitch:vod] Extracting URL: https://www.twitch.tv/videos/2301")
            onLine("fgc-progress 1048576 NA 3145728.0 524288.5 4")
            onLine("fgc-progress 3145728 NA 3145728.0 524288.5 0")
            onLine("[FixupM3u8] Fixing MPEG-TS in MP4 container")
            project.resolve("vods").resolve("2301.mp4").writeText("video")
            0
        }

        override fun run(command: List<String>, timeout: Duration): ProcessResult = error("the fetcher only streams")

        override fun stream(command: List<String>, onLine: (String) -> Unit): Int {
            commands += command
            return when {
                command[0] == tools.ytDlp -> {
                    calls += "yt-dlp"
                    ytDlp(onLine)
                }
                command[0] == tools.ffprobe && "json" in command -> {
                    calls += "ffprobe info"
                    infoOutput.forEach(onLine)
                    0
                }
                command[0] == tools.ffprobe -> {
                    calls += "ffprobe keyframes"
                    keyframeOutput.forEach(onLine)
                    0
                }
                else -> error("unexpected program ${command[0]}")
            }
        }
    }

    private val runner = FakeRunner()
    private val progress = mutableListOf<DownloadProgress>()

    private fun fetcher(tools: DownloadTools? = this.tools) = YtDlpVodFetcher({ tools }, runner, gate)

    private suspend fun fetch(fetcher: YtDlpVodFetcher = fetcher()): FetchResult =
        fetcher.fetch(folder, vod, onProgress = { progress += it }, onChecking = { runner.calls += "checking" })

    /** The fake yt-dlp prints [lines] and stops with error code 1. */
    private fun ytDlpFails(vararg lines: String): String {
        runner.ytDlp = { onLine ->
            onLine("[twitch:vod] Extracting URL: https://www.twitch.tv/videos/2301")
            lines.forEach(onLine)
            1
        }
        return (listOf("[twitch:vod] Extracting URL: https://www.twitch.tv/videos/2301") + lines).joinToString("\n")
    }

    @Test
    fun `a finished download is probed and its keyframes cached`() = runTest {
        val result = fetch()

        assertEquals(FetchResult.Done("vods/2301.mp4", media), result)
        val vods = project.resolve("vods").toString()
        assertEquals(YtDlpCommand.download("/tools/yt-dlp", "/tools/ffmpeg", vods, "2301"), runner.commands[0])
        val file = project.resolve("vods").resolve("2301.mp4").toString()
        assertEquals(MediaProbe.infoCommand("/tools/ffmpeg/ffprobe", file), runner.commands[1])
        assertEquals(MediaProbe.keyframesCommand("/tools/ffmpeg/ffprobe", file), runner.commands[2])
        assertEquals(listOf(DownloadProgress(1048576, 3145728, 524288, 4), DownloadProgress(3145728, 3145728, 524288, 0)), progress)
        assertEquals(listOf("yt-dlp", "checking", "ffprobe info", "ffprobe keyframes"), runner.calls)
        assertEquals(listOf(0L, 1_000_000L, 2_000_000L), KeyframeCache.read(project, "2301"))
        assertTrue(gate.tryStartUpdate(), "the gate is released")
    }

    @Test
    fun `an expired vod`() = runTest {
        ytDlpFails("ERROR: [twitch:vod] v2301: Video 2301 does not exist")

        assertEquals(FetchResult.Unavailable, fetch())
        assertEquals(listOf("yt-dlp"), runner.calls)
    }

    @Test
    fun `a subscriber-only vod`() = runTest {
        ytDlpFails(
            "ERROR: [twitch:vod] v2301: You must be logged into an account that has access to this subscriber-only content. " +
                "Use --cookies-from-browser or --cookies for the authentication.",
        )

        assertEquals(FetchResult.SubscribersOnly, fetch())
    }

    @Test
    fun `a lost connection`() = runTest {
        ytDlpFails(
            "fgc-progress 1048576 NA 3145728.0 524288.5 4",
            "ERROR: unable to download video data: <urlopen error [Errno 8] nodename nor servname provided, or not known>",
        )

        assertEquals(FetchResult.ConnectionLost, fetch())
        assertEquals(1, progress.size)
    }

    @Test
    fun `outdated yt-dlp shows the update hint`() = runTest {
        val output = ytDlpFails(
            "ERROR: [twitch:vod] v2301: Unable to extract foo; please report this issue on  " +
                "https://github.com/yt-dlp/yt-dlp/issues?q= , filling out the appropriate issue template. " +
                "Confirm you are on the latest version using  yt-dlp -U",
        )

        val result = assertIs<FetchResult.Failed>(fetch())
        assertEquals(ToolMessages.downloadFailed("Unable to extract foo", output), result.message)
        assertTrue(ToolMessages.OUTDATED_HINT in result.message, result.message)
    }

    @Test
    fun `an error without a message gives the error code`() = runTest {
        val output = ytDlpFails("something odd")

        assertEquals(FetchResult.Failed(ToolMessages.downloadFailed("yt-dlp stopped with error code 1", output)), fetch())
    }

    @Test
    fun `yt-dlp ends without saving the video`() = runTest {
        runner.ytDlp = { 0 }

        assertEquals(FetchResult.Failed(ToolMessages.downloadFailed("yt-dlp finished but saved no video", "")), fetch())
        assertEquals(listOf("yt-dlp"), runner.calls)
    }

    @Test
    fun `no tools`() = runTest {
        val result = fetch(fetcher(tools = null))

        assertEquals(
            FetchResult.Failed(ToolMessages.stepBlocked(VideoTool.YT_DLP, ToolStatus.Missing("video tools folder not found"))),
            result,
        )
        assertTrue(runner.calls.isEmpty())
    }

    @Test
    fun `does not start while yt-dlp is being updated`() = runTest {
        assertTrue(gate.tryStartUpdate())

        assertEquals(FetchResult.Failed(DownloadMessages.UPDATING_YT_DLP), fetch())
        assertTrue(runner.calls.isEmpty())

        gate.endUpdate()
        assertTrue(gate.tryStartUpdate(), "the failed fetch holds nothing")
    }

    @Test
    fun `cancelling stops yt-dlp`() = runTest {
        val started = CompletableDeferred<Unit>()
        val interrupted = CompletableDeferred<Unit>()
        runner.ytDlp = {
            started.complete(Unit)
            try {
                Thread.sleep(Long.MAX_VALUE)
            } catch (e: InterruptedException) {
                interrupted.complete(Unit)
                throw e
            }
            0
        }

        val fetching = async { fetch() }
        started.await()
        fetching.cancel()

        assertFailsWith<CancellationException> { fetching.await() }
        assertTrue(interrupted.isCompleted, "yt-dlp saw the interrupt")
        assertTrue(gate.tryStartUpdate(), "the gate is released")
    }

    @Test
    fun `an unreadable video fails`() = runTest {
        val fetcher = YtDlpVodFetcher({ tools }, object : ProcessRunner by runner {
            override fun stream(command: List<String>, onLine: (String) -> Unit): Int =
                if (command[0] == tools.ffprobe) 1.also { onLine("vods/2301.mp4: Invalid data found when processing input") }
                else runner.stream(command, onLine)
        }, gate)

        assertEquals(FetchResult.Failed(DownloadMessages.failed("the downloaded video couldn't be read")), fetch(fetcher))
        assertFalse(KeyframeCache.file(project, "2301").exists())
    }

    @Test
    fun `discard deletes the vod's files only`() {
        val vods = project.resolve("vods").createDirectories()
        vods.resolve("2301.mp4.part").writeText("12345")
        listOf("2301.mp4.part.ytdl", "2301.temp.mp4", "23011.mp4", "23011.mp4.part").forEach { vods.resolve(it).writeText("x") }
        KeyframeCache.write(project, "2301", listOf(0))
        KeyframeCache.write(project, "23011", listOf(0))
        val fetcher = fetcher()

        assertEquals(5, fetcher.partialBytes(folder, "2301"))
        assertEquals(0, fetcher.partialBytes(folder, "999"))

        fetcher.discard(folder, "2301")

        assertEquals(listOf("23011.mp4", "23011.mp4.part"), vods.listDirectoryEntries().map { it.name }.sorted())
        assertFalse(KeyframeCache.file(project, "2301").exists())
        assertTrue(KeyframeCache.file(project, "23011").exists())
        assertEquals(0, fetcher.partialBytes(folder, "2301"))
    }

    @Test
    fun `discard deletes what it can and doesn't throw`() {
        val vods = project.resolve("vods").createDirectories()
        vods.resolve("2301.mp4.part").writeText("12345")
        // A non-empty folder where the keyframe cache should be: deleting it fails, like a file in use on Windows.
        KeyframeCache.file(project, "2301").createDirectories().resolve("inside").writeText("x")

        fetcher().discard(folder, "2301")

        assertEquals(emptyList(), vods.listDirectoryEntries())
        assertTrue(KeyframeCache.file(project, "2301").exists())
    }

    @Test
    fun `discard with nothing downloaded`() {
        fetcher().discard(folder, "2301")
    }
}
