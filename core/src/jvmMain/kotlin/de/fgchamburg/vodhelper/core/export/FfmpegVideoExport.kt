package de.fgchamburg.vodhelper.core.export

import de.fgchamburg.vodhelper.core.download.KeyframeCache
import de.fgchamburg.vodhelper.core.download.MediaProbe
import de.fgchamburg.vodhelper.core.tools.ProcessRunner
import de.fgchamburg.vodhelper.core.tools.ToolMessages
import de.fgchamburg.vodhelper.core.tools.ToolStatus
import de.fgchamburg.vodhelper.core.tools.VideoTool
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import kotlin.io.path.deleteIfExists

/** Paths of the bundled ffmpeg and ffprobe. */
data class ExportTools(val ffmpeg: String, val ffprobe: String)

/**
 * Exports with ffmpeg: each match's video and audio into `<project>/cache/export-work/`, then one join into
 * `.<name>.mp4.part` in the output folder, a length check, and a rename. The work folder and the `.part` file are
 * always removed, so a failure or a cancel leaves nothing new behind.
 */
class FfmpegVideoExport(
    /** Null when the video tools folder isn't found. */
    private val tools: () -> ExportTools?,
    private val runner: ProcessRunner,
) : VideoExport {
    override fun export(request: ExportRequest, onProgress: (ExportProgress) -> Unit): ExportResult {
        val tools = tools() ?: return ExportResult.Failed(
            ToolMessages.stepBlocked(VideoTool.FFMPEG, ToolStatus.Missing("video tools folder not found")),
        )
        val projectFolder = Path.of(request.projectFolder)
        onProgress(ExportProgress.Preparing)
        val plan = when (
            val result = ExportPlanner.plan(request.project) { vod ->
                val file = vod.localFile ?: return@plan null
                KeyframeCache.readOrBuild(projectFolder, vod.id, projectFolder.resolve(file), tools.ffprobe, runner)
            }
        ) {
            is PlanResult.Refused -> return ExportResult.Failed(result.message)
            is PlanResult.Ready -> result.plan
        }
        val output = Path.of(request.outputFolder)
        val videoName = ExportNames.video(request.title)
        val descriptionName = ExportNames.description(request.title)
        val work = projectFolder.resolve("cache").resolve(WORK_FOLDER)
        val part = output.resolve(".$videoName.part")
        val descriptionPart = output.resolve(".$descriptionName.part")
        // The work folder is emptied before and after; an export must never be written into it.
        if (output.toAbsolutePath().normalize().startsWith(work.toAbsolutePath().normalize())) {
            return ExportResult.Failed(ExportMessages.failed(ExportMessages.INSIDE_PROJECT_CACHE))
        }
        try {
            deleteTree(work)
            Files.createDirectories(work)
            Files.createDirectories(output)
            // Each piece's length; a match to the end of its VOD ends with its picture, not the file.
            val cuts = mutableListOf<Long>()
            return write(plan, tools, projectFolder, work, part, cuts, onProgress) ?: run {
                checkInterrupted()
                onProgress(ExportProgress.Checking)
                val actual = lengthMillis(tools, part) ?: return ExportResult.Failed(ExportMessages.failed("The exported video can't be read."))
                val expected = cuts.sum() / 1000
                if (!ExportCommands.lengthMatches(actual, expected, plan.segments.size)) {
                    return ExportResult.Failed(ExportMessages.wrongLength(actual, expected))
                }
                Files.writeString(descriptionPart, plan.description.text)
                val video = output.resolve(videoName)
                val description = output.resolve(descriptionName)
                // Last chance to cancel; the description goes first, so a failed move never pairs a new video with an old description.
                checkInterrupted()
                move(descriptionPart, description)
                move(part, video)
                ExportResult.Done(video.toString(), description.toString(), actual, plan.segments.size, plan.reencodedVods)
            }
        } catch (e: IOException) {
            return ExportResult.Failed(ExportMessages.failed(e.message ?: "a file couldn't be written."))
        } finally {
            runCatching { deleteTree(work) }
            runCatching { part.deleteIfExists() }
            runCatching { descriptionPart.deleteIfExists() }
        }
    }

    /** Cuts every match and joins them into [part], adding each piece's length to [cuts]; a failure result, or null when it worked. */
    private fun write(
        plan: ExportPlan,
        tools: ExportTools,
        projectFolder: Path,
        work: Path,
        part: Path,
        cuts: MutableList<Long>,
        onProgress: (ExportProgress) -> Unit,
    ): ExportResult.Failed? {
        val total = plan.cutMicros.toDouble().coerceAtLeast(1.0)
        var done = 0L
        val count = plan.segments.size
        plan.segments.forEachIndexed { i, segment ->
            val input = projectFolder.resolve(segment.file).toString()
            val name = (i + 1).toString().padStart(3, '0')
            fun report(half: Int, micros: Long) {
                val within = (half * 0.5 + 0.5 * (micros.toDouble() / segment.cutMicros.coerceAtLeast(1)).coerceIn(0.0, 1.0))
                onProgress(ExportProgress.Cutting(i + 1, count, CUT_SHARE * (done + within * segment.cutMicros) / total))
            }
            report(0, 0)
            val videoCommand = if (segment.reencode) {
                ExportCommands.videoReencode(tools.ffmpeg, input, segment.startMicros, segment.endMicros, plan.video, work.resolve("$name.ts").toString())
            } else {
                val limit = segment.endMicros?.let { end ->
                    val lines = probe(ExportCommands.endPackets(tools.ffprobe, input, end)) ?: return failedProbe()
                    ExportCommands.copyLimitMicros(lines, end)
                        ?: return ExportResult.Failed(ExportMessages.failed(ExportMessages.notACutPoint(segment.number)))
                }
                ExportCommands.videoCopy(tools.ffmpeg, input, segment.startMicros, limit, work.resolve("$name.ts").toString())
            }
            run(videoCommand, ExportMessages.cutting(i + 1, count)) { report(0, it) }?.let { return it }
            // Cut to the end of the VOD, the picture and the sound may end at different times; the sound is cut to the
            // picture's length so every later match stays in sync.
            val audioEnd = segment.endMicros ?: run {
                val lines = probe(ExportCommands.pieceLength(tools.ffprobe, work.resolve("$name.ts").toString())) ?: return failedProbe()
                val length = lines.firstNotNullOfOrNull { MediaProbe.micros(it) } ?: return failedProbe()
                segment.startMicros + length
            }
            cuts += audioEnd - segment.startMicros
            val audioCommand = ExportCommands.audio(tools.ffmpeg, input, segment.startMicros, audioEnd, plan.audio, work.resolve("$name.flac").toString())
            run(audioCommand, ExportMessages.cutting(i + 1, count)) { report(1, it) }?.let { return it }
            done += segment.cutMicros
        }
        val names = plan.segments.indices.map { (it + 1).toString().padStart(3, '0') }
        val videoList = work.resolve("video.txt")
        val audioList = work.resolve("audio.txt")
        Files.writeString(videoList, ExportCommands.concatList(names.map { "$it.ts" }))
        Files.writeString(audioList, ExportCommands.concatList(names.map { "$it.flac" }))
        onProgress(ExportProgress.Joining(CUT_SHARE))
        val join = ExportCommands.join(tools.ffmpeg, videoList.toString(), audioList.toString(), plan.audio, part.toString())
        return run(join, ExportMessages.JOINING) { micros ->
            onProgress(ExportProgress.Joining(CUT_SHARE + (1 - CUT_SHARE) * (micros / total).coerceIn(0.0, 1.0)))
        }
    }

    /** Runs an ffmpeg call, giving its progress in µs; a failure result, or null when it worked. */
    private fun run(command: List<String>, step: String, onMicros: (Long) -> Unit): ExportResult.Failed? {
        val last = ArrayDeque<String>()
        val code = runner.stream(command) { line ->
            val micros = ExportCommands.progressMicros(line)
            if (micros != null) {
                onMicros(micros)
            } else if (!line.contains('=')) {
                last.addLast(line)
                if (last.size > 5) last.removeFirst()
            }
        }
        checkInterrupted()
        if (code == 0) return null
        return ExportResult.Failed(ExportMessages.failed(ExportMessages.toolFailed(step.removeSuffix("…").lowercase(), last.lastOrNull())))
    }

    private fun lengthMillis(tools: ExportTools, video: Path): Long? =
        probe(MediaProbe.infoCommand(tools.ffprobe, video.toString()))?.let { MediaProbe.parseInfo(it.joinToString("\n"))?.durationMillis }

    /** An ffprobe call's output lines; null when it fails. Streamed, so a cancel stops ffprobe before cleanup. */
    private fun probe(command: List<String>): List<String>? {
        val lines = mutableListOf<String>()
        val code = runner.stream(command) { synchronized(lines) { lines += it } }
        checkInterrupted()
        return synchronized(lines) { lines.toList() }.takeIf { code == 0 }
    }

    private fun failedProbe() = ExportResult.Failed(ExportMessages.failed("ffprobe couldn't read a video."))

    private fun move(from: Path, to: Path) {
        try {
            Files.move(from, to, ATOMIC_MOVE, REPLACE_EXISTING)
        } catch (e: AtomicMoveNotSupportedException) {
            Files.move(from, to, REPLACE_EXISTING)
        }
    }

    private fun checkInterrupted() {
        if (Thread.interrupted()) throw InterruptedException("export cancelled")
    }

    private fun deleteTree(dir: Path) {
        if (!Files.exists(dir)) return
        Files.walk(dir).use { paths -> paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) } }
    }

    companion object {
        const val WORK_FOLDER = "export-work"
        private const val CUT_SHARE = 0.9
    }
}
