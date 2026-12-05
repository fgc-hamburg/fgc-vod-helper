package de.fgchamburg.vodhelper.core.download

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
