package de.fgchamburg.vodhelper.core.tools

import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.zip.ZipFile
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * "Check for update" in Settings: installs the newest yt-dlp release into [store] when it is newer than the
 * one in use. Only yt-dlp changes (ffmpeg, used for exports, is never touched), and the new copy must pass
 * its checksum and run before it is used, so a failed update leaves the previous copy in use.
 */
@OptIn(ExperimentalPathApi::class)
class YtDlpUpdater(
    private val store: YtDlpUpdateStore,
    private val releases: YtDlpReleases,
    private val runner: ProcessRunner,
    private val os: HostOs,
    // Generous: on macOS the first run of freshly downloaded files waits for the system security check.
    private val timeout: Duration = 120.seconds,
) {
    private class Failure(val reason: String) : Exception(reason)

    /** [currentVersion] is the version in use, or null when yt-dlp is missing or broken. */
    fun update(currentVersion: String?): YtDlpUpdateResult = try {
        val latest = step({ "couldn't reach GitHub: ${it.message ?: it::class.simpleName}" }) { releases.latestVersion() }
        // The name becomes a folder name, so it must be a plain version.
        if (ToolVersionParser.ytDlp(latest) == null) throw Failure("unexpected release name \"$latest\"")
        if (currentVersion != null && YtDlpVersions.compare(latest, currentVersion) <= 0) {
            YtDlpUpdateResult.UpToDate(currentVersion)
        } else {
            install(latest)
            YtDlpUpdateResult.Updated(latest)
        }
    } catch (e: Failure) {
        YtDlpUpdateResult.Failed(e.reason, previousStillWorks = currentVersion != null)
    } catch (e: Exception) {
        // Anything unforeseen still ends as a clean failure, so Settings never stays on "Looking…".
        YtDlpUpdateResult.Failed(e.message ?: e::class.simpleName ?: "unknown error", previousStillWorks = currentVersion != null)
    }

    private fun install(version: String) {
        val saveFailed = { e: Exception -> "couldn't save it: ${e.message ?: e::class.simpleName}" }
        step(saveFailed) { store.removeUnused() }
        val staging = step(saveFailed) { store.newStagingDir() }
        try {
            val asset = VideoToolsLayout.ytDlpAsset(os)
            val downloadFailed = { e: Exception -> "couldn't download it: ${e.message ?: e::class.simpleName}" }
            val sumsFile = staging.resolve("SHA2-256SUMS")
            step(downloadFailed) { releases.download(version, "SHA2-256SUMS", sumsFile) }
            val sums = step(downloadFailed) { Sha256Sums.parse(Files.readString(sumsFile)) }
            val expected = sums[asset] ?: throw Failure("the release has no $asset")
            val zip = staging.resolve(asset)
            step(downloadFailed) { releases.download(version, asset, zip) }
            if (step(downloadFailed) { sha256(zip) } != expected) throw Failure("the download was damaged")

            val unpacked = staging.resolve("unpacked")
            step({ "couldn't unpack it" }) { unzip(zip, unpacked) }
            val launcher = unpacked.resolve(VideoToolsLayout.ytDlpLauncher(os))
            if (os == HostOs.MAC) launcher.toFile().setExecutable(true, false)
            val ran = step({ "the new version didn't start" }) { runner.run(listOf(launcher.toString(), "--version"), timeout) }
            if (ran.exitCode != 0 || ToolVersionParser.ytDlp(ran.output) != version) throw Failure("the new version didn't start")

            step(saveFailed) { store.install(unpacked, version) }
        } finally {
            runCatching { staging.deleteRecursively() }
        }
        // Best effort, after the switch: the old copy may still be running.
        runCatching { store.removeUnused() }
    }

    private fun <T> step(reason: (Exception) -> String, block: () -> T): T = try {
        block()
    } catch (e: Failure) {
        throw e
    } catch (e: Exception) {
        throw Failure(reason(e))
    }

    private fun sha256(file: Path): String {
        val digest = MessageDigest.getInstance("SHA-256")
        Files.newInputStream(file).use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Unpacks [zip] into [dir]; refuses entries that would land outside it (zip-slip). */
    private fun unzip(zip: Path, dir: Path) {
        val base = Files.createDirectories(dir).toRealPath()
        ZipFile(zip.toFile()).use { file ->
            for (entry in file.entries().asSequence()) {
                val target = base.resolve(entry.name).normalize()
                require(target.startsWith(base) && target != base) { "zip entry outside the folder: ${entry.name}" }
                if (entry.isDirectory) {
                    Files.createDirectories(target)
                } else {
                    Files.createDirectories(target.parent)
                    file.getInputStream(entry).use { Files.copy(it, target) }
                }
            }
        }
    }
}
