package de.fgchamburg.vodhelper.core.download

import de.fgchamburg.vodhelper.core.project.Vod
import de.fgchamburg.vodhelper.core.tools.ProcessRunner
import de.fgchamburg.vodhelper.core.tools.ToolMessages
import de.fgchamburg.vodhelper.core.tools.ToolStatus
import de.fgchamburg.vodhelper.core.tools.VideoTool
import de.fgchamburg.vodhelper.core.tools.YtDlpErrors
import de.fgchamburg.vodhelper.core.tools.YtDlpGate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name

/** Paths of the tools a download needs. [ffmpegDir] holds ffmpeg and ffprobe. */
data class DownloadTools(val ytDlp: String, val ffmpegDir: String, val ffprobe: String)

/**
 * Downloads a VOD into `<project>/vods/<id>.mp4` with yt-dlp, then reads its length and settings with ffprobe
 * and caches its keyframes ([KeyframeCache]).
 */
class YtDlpVodFetcher(
    /** Asked at every download, so an updated yt-dlp is used. Null when the video tools folder isn't found. */
    private val tools: () -> DownloadTools?,
    private val runner: ProcessRunner,
    private val gate: YtDlpGate,
) : VodFetcher {
    /** Runs on an IO thread; cancelling interrupts it, which stops the running program. */
    override suspend fun fetch(folder: String, vod: Vod, onProgress: (DownloadProgress) -> Unit, onChecking: () -> Unit): FetchResult =
        runInterruptible(Dispatchers.IO) {
            val tools = tools() ?: return@runInterruptible FetchResult.Failed(
                ToolMessages.stepBlocked(VideoTool.YT_DLP, ToolStatus.Missing("video tools folder not found")),
            )
            if (!gate.tryStartDownload()) return@runInterruptible FetchResult.Failed(DownloadMessages.UPDATING_YT_DLP)
            try {
                download(tools, Path.of(folder), vod.id, onProgress, onChecking)
            } finally {
                gate.endDownload()
            }
        }

    private fun download(
        tools: DownloadTools,
        project: Path,
        vodId: String,
        onProgress: (DownloadProgress) -> Unit,
        onChecking: () -> Unit,
    ): FetchResult {
        val vodsDir = Files.createDirectories(project.resolve(VODS))
        // Only the last lines matter for the error, and yt-dlp may print many over hours.
        val kept = ArrayDeque<String>()
        val code = runner.stream(YtDlpCommand.download(tools.ytDlp, tools.ffmpegDir, vodsDir.toString(), vodId)) { line ->
            val progress = YtDlpProgress.parse(line)
            if (progress != null) {
                onProgress(progress)
            } else {
                kept.addLast(line)
                if (kept.size > KEPT_LINES) kept.removeFirst()
            }
        }
        val output = kept.joinToString("\n")
        if (code != 0) {
            return when {
                YtDlpErrors.subscribersOnly(output) -> FetchResult.SubscribersOnly
                YtDlpErrors.unavailable(output) -> FetchResult.Unavailable
                YtDlpErrors.connectionLost(output) -> FetchResult.ConnectionLost
                else -> FetchResult.Failed(
                    ToolMessages.downloadFailed(YtDlpErrors.errorReason(output) ?: "yt-dlp stopped with error code $code", output),
                )
            }
        }
        val file = vodsDir.resolve(YtDlpCommand.fileName(vodId))
        if (!file.isRegularFile()) return FetchResult.Failed(ToolMessages.downloadFailed("yt-dlp finished but saved no video", output))

        onChecking()
        val info = mutableListOf<String>()
        val infoCode = runner.stream(MediaProbe.infoCommand(tools.ffprobe, file.toString())) { info += it }
        val media = MediaProbe.parseInfo(info.joinToString("\n"))
        if (infoCode != 0 || media == null) return UNREADABLE
        val keyframes = mutableListOf<Long>()
        val keyframesCode = runner.stream(MediaProbe.keyframesCommand(tools.ffprobe, file.toString())) { line ->
            MediaProbe.keyframeMicros(line)?.let { keyframes += it }
        }
        if (keyframesCode != 0 || keyframes.isEmpty()) return UNREADABLE
        KeyframeCache.write(project, vodId, keyframes.sorted())
        return FetchResult.Done("$VODS/${file.name}", media)
    }

    /**
     * The finished file and yt-dlp's partial files (`<id>.mp4.part`, `.part.ytdl`, `.part-Frag*`, `<id>.temp.mp4`).
     * Best effort: a file that can't be deleted (e.g. still in use on Windows) is left behind, the others still go.
     */
    override fun discard(folder: String, vodId: String) {
        val project = Path.of(folder)
        val vodsDir = project.resolve(VODS)
        val vodFiles = runCatching {
            if (Files.isDirectory(vodsDir)) vodsDir.listDirectoryEntries().filter { it.name.startsWith("$vodId.") && it.isRegularFile() } else emptyList()
        }.getOrDefault(emptyList())
        (vodFiles + listOf(KeyframeCache.file(project, vodId))).forEach { runCatching { Files.deleteIfExists(it) } }
    }

    override fun partialBytes(folder: String, vodId: String): Long {
        val part = Path.of(folder).resolve(VODS).resolve(YtDlpCommand.fileName(vodId) + ".part")
        return if (part.isRegularFile()) Files.size(part) else 0
    }

    private companion object {
        const val VODS = "vods"
        const val KEPT_LINES = 200
        val UNREADABLE = FetchResult.Failed(DownloadMessages.failed("the downloaded video couldn't be read"))
    }
}
