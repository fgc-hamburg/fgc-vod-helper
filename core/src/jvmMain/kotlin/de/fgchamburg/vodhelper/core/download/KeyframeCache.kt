package de.fgchamburg.vodhelper.core.download

import de.fgchamburg.vodhelper.core.tools.ProcessRunner
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/**
 * A downloaded VOD's keyframe times in `<project>/cache/<vodId>.keyframes.txt`: one whole number of
 * microseconds per line, ascending, "\n" after each. A cache: rebuilt with the same ffprobe call when missing.
 */
object KeyframeCache {
    fun file(projectFolder: Path, vodId: String): Path = projectFolder.resolve("cache").resolve("$vodId.keyframes.txt")

    /** Written atomically (temp file + move), so a crash never leaves half a list. */
    fun write(projectFolder: Path, vodId: String, micros: List<Long>) {
        val target = file(projectFolder, vodId)
        Files.createDirectories(target.parent)
        val tmp = Files.createTempFile(target.parent, "$vodId.keyframes", ".tmp")
        try {
            Files.writeString(tmp, micros.joinToString("") { "$it\n" })
            Files.move(tmp, target, ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(tmp)
        }
    }

    /** Reads [video]'s keyframes with ffprobe, ascending; null when ffprobe fails or finds none. */
    fun probe(ffprobe: String, video: Path, runner: ProcessRunner): List<Long>? {
        val keyframes = mutableListOf<Long>()
        val code = runner.stream(MediaProbe.keyframesCommand(ffprobe, video.toString())) { line ->
            MediaProbe.keyframeMicros(line)?.let { keyframes += it }
        }
        return keyframes.sorted().takeIf { code == 0 && it.isNotEmpty() }
    }

    /**
     * The cached list, or one rebuilt from [video] with ffprobe and cached when it's missing.
     * Null when it can't be read or rebuilt ([ffprobe] null: the bundled ffprobe isn't there).
     */
    fun readOrBuild(projectFolder: Path, vodId: String, video: Path, ffprobe: String?, runner: ProcessRunner): List<Long>? {
        read(projectFolder, vodId)?.takeIf { it.isNotEmpty() }?.let { return it }
        if (ffprobe == null) return null
        val keyframes = try {
            probe(ffprobe, video, runner)
        } catch (e: IOException) {
            null
        } ?: return null
        // The list is usable even if the cache can't be written; it's rebuilt next time.
        runCatching { write(projectFolder, vodId, keyframes) }
        return keyframes
    }

    /** Null when the file is missing or unreadable. */
    fun read(projectFolder: Path, vodId: String): List<Long>? {
        val text = try {
            Files.readString(file(projectFolder, vodId))
        } catch (e: IOException) {
            return null
        }
        return text.lines().filter { it.isNotEmpty() }.map { it.toLongOrNull() ?: return null }
    }
}
