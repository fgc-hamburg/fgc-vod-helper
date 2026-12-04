package de.fgchamburg.vodhelper.core.tools

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively
import kotlin.io.path.name

data class InstalledYtDlp(val version: String, val dir: Path)

/**
 * The yt-dlp copies updated from Settings, in `<app data>/tools/yt-dlp`: one folder per install, named after
 * its version (`2026.11.23`, or `2026.11.23-1` when reinstalled), and `current.txt` naming the one in use.
 * `current.txt` is only switched (atomically) once the new folder is complete and has run, and a folder is
 * never written to once installed, so a failed or interrupted update never changes the copy in use.
 */
@OptIn(ExperimentalPathApi::class)
class YtDlpUpdateStore(val dir: Path) {
    private val marker: Path get() = dir.resolve(MARKER)

    /** The copy in use, or null when there is none (or it is incomplete). */
    fun installed(os: HostOs): InstalledYtDlp? {
        val folderName = currentFolderName() ?: return null
        val folder = dir.resolve(folderName)
        if (!Files.isRegularFile(folder.resolve(VideoToolsLayout.ytDlpLauncher(os)))) return null
        return InstalledYtDlp(folderName.substringBefore('-'), folder)
    }

    /** An empty folder inside [dir] to download and unpack into; [install] moves it into place. */
    fun newStagingDir(): Path {
        Files.createDirectories(dir)
        return Files.createTempDirectory(dir, STAGING_PREFIX)
    }

    /** Moves the complete folder [staged] into place for [version] and makes it the copy in use. */
    fun install(staged: Path, version: String) {
        // Never reuse a folder: the copy in use may already be named after this version.
        val folderName = (sequenceOf(version) + generateSequence(1) { it + 1 }.map { "$version-$it" })
            .first { !Files.exists(dir.resolve(it)) }
        Files.move(staged, dir.resolve(folderName), ATOMIC_MOVE)
        val tmp = Files.createTempFile(dir, "current", ".tmp")
        try {
            Files.writeString(tmp, folderName + "\n")
            Files.move(tmp, marker, ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(tmp)
        }
    }

    /**
     * Deletes everything except the copy in use: older installs and leftovers of interrupted updates.
     * Best effort: a running yt-dlp can keep its files locked on Windows; those go next time.
     */
    fun removeUnused() {
        if (!Files.isDirectory(dir)) return
        val keep = currentFolderName()
        Files.list(dir).use { it.toList() }
            .filter { it.name != MARKER && it.name != keep }
            .forEach { runCatching { it.deleteRecursively() } }
    }

    private fun currentFolderName(): String? {
        val text = runCatching { Files.readString(marker) }.getOrNull()?.trim() ?: return null
        return text.takeIf { FOLDER_NAME.matches(it) }
    }

    private companion object {
        const val MARKER = "current.txt"
        const val STAGING_PREFIX = ".staging-"
        val FOLDER_NAME = Regex("""^\d{4}\.\d{2}\.\d{2}(\.\d+)?(-\d+)?$""")
    }
}
