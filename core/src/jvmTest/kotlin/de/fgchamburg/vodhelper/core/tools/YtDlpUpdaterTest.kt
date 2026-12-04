package de.fgchamburg.vodhelper.core.tools

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.isExecutable
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.relativeTo
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalPathApi::class)
class YtDlpUpdaterTest {
    private val temp: Path = Files.createTempDirectory("yt-dlp-updater")
    private val bundled: Path = temp.resolve("app-resources")
    private val appData: Path = temp.resolve("app-data")
    private val storeDir: Path = appData.resolve("tools").resolve("yt-dlp")
    private val store = YtDlpUpdateStore(storeDir)

    /** Fake GitHub: [latest] and the files of each release, keyed "version/asset". */
    private inner class FakeReleases : YtDlpReleases {
        var latest: () -> String = { "2026.11.23" }
        val files = mutableMapOf<String, () -> ByteArray>()
        val downloads = mutableListOf<String>()

        override fun latestVersion(): String = latest()

        override fun download(version: String, asset: String, target: Path) {
            downloads += "$version/$asset"
            val bytes = files["$version/$asset"] ?: throw IOException("HTTP 404")
            target.writeBytes(bytes())
        }

        fun publish(version: String, os: HostOs = HostOs.MAC, zip: ByteArray = buildZip(version, os), sums: String? = null) {
            val asset = VideoToolsLayout.ytDlpAsset(os)
            files["$version/$asset"] = { zip }
            files["$version/SHA2-256SUMS"] = { (sums ?: "${sha256(zip)}  $asset\n${"0".repeat(64)}  yt-dlp\n").toByteArray() }
        }
    }

    private val releases = FakeReleases()
    private val commands = mutableListOf<List<String>>()

    /** By default each new copy answers with the version in its launcher file, like real yt-dlp. */
    private var runAnswer: (Path) -> ProcessResult = { launcher -> ProcessResult(0, launcher.readText().removePrefix("yt-dlp ") + "\n") }
    private val runner = ProcessRunner { command, _ ->
        commands += command
        runAnswer(Path.of(command[0]))
    }

    private fun updater(os: HostOs = HostOs.MAC) = YtDlpUpdater(store, releases, runner, os)

    @AfterTest
    fun tearDown() = temp.deleteRecursively()

    private fun buildZip(version: String, os: HostOs, extra: Map<String, String> = emptyMap()): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            val entries = mapOf(
                "_internal/" to null,
                "_internal/base_library.zip" to "python stdlib $version",
                VideoToolsLayout.ytDlpLauncher(os) to "yt-dlp $version",
            ) + extra
            for ((name, text) in entries) {
                zip.putNextEntry(ZipEntry(name))
                text?.let { zip.write(it.toByteArray()) }
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun sha256(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** Every file under [dir] with its text, so a test can tell nothing changed. */
    private fun snapshot(dir: Path): Map<String, String> =
        if (!Files.exists(dir)) emptyMap()
        else Files.walk(dir).use { s ->
            s.filter { Files.isRegularFile(it) }.toList().associate { it.relativeTo(dir).toString() to it.readText() }
        }

    private fun storeEntries(): Set<String> = Files.list(storeDir).use { s -> s.map { it.name }.toList().toSet() }

    private fun bundledCopy() {
        bundled.resolve("yt-dlp").createDirectories().resolve("yt-dlp_macos").writeText("yt-dlp 2026.10.26")
        bundled.resolve("ffmpeg").createDirectories().resolve("ffmpeg").writeText("ffmpeg 8.1.2")
    }

    /** A first successful update to 2026.11.23: the "previous version" for the failure tests. */
    private fun installPrevious() {
        releases.publish("2026.11.23")
        assertEquals(YtDlpUpdateResult.Updated("2026.11.23"), updater().update("2026.10.26"))
        commands.clear()
        releases.downloads.clear()
        releases.latest = { "2026.12.01" }
    }

    private fun assertPreviousStillInUse(before: Map<String, String>) {
        assertEquals(InstalledYtDlp("2026.11.23", storeDir.resolve("2026.11.23")), store.installed(HostOs.MAC))
        assertEquals(before, snapshot(storeDir))
        assertEquals(setOf("current.txt", "2026.11.23"), storeEntries(), "no staging folder left behind")
    }

    @Test
    fun `installs the newer release into app data`() {
        bundledCopy()
        val bundledBefore = snapshot(bundled)
        releases.publish("2026.11.23")

        assertEquals(YtDlpUpdateResult.Updated("2026.11.23"), updater().update("2026.10.26"))

        val folder = storeDir.resolve("2026.11.23")
        assertEquals(InstalledYtDlp("2026.11.23", folder), store.installed(HostOs.MAC))
        assertEquals("yt-dlp 2026.11.23", folder.resolve("yt-dlp_macos").readText())
        assertEquals("python stdlib 2026.11.23", folder.resolve("_internal/base_library.zip").readText())
        assertTrue(folder.resolve("yt-dlp_macos").isExecutable())
        assertEquals(listOf("2026.11.23/SHA2-256SUMS", "2026.11.23/yt-dlp_macos.zip"), releases.downloads.sorted())
        assertEquals("--version", commands.single()[1], "the new copy was run before it was used")
        // Only yt-dlp's own folder in app data changed; the app's bundled tools (ffmpeg for exports) didn't.
        assertEquals(bundledBefore, snapshot(bundled))
        assertEquals(listOf("tools"), Files.list(appData).use { s -> s.map { it.name }.toList() })
        assertEquals(setOf("current.txt", "2026.11.23"), storeEntries())
    }

    @Test
    fun `windows uses the windows build`() {
        releases.publish("2026.11.23", HostOs.WINDOWS)

        assertEquals(YtDlpUpdateResult.Updated("2026.11.23"), updater(HostOs.WINDOWS).update("2026.10.26"))

        assertEquals(listOf("2026.11.23/SHA2-256SUMS", "2026.11.23/yt-dlp_win.zip"), releases.downloads.sorted())
        assertEquals(storeDir.resolve("2026.11.23"), store.installed(HostOs.WINDOWS)?.dir)
        assertEquals("yt-dlp.exe", Path.of(commands.single()[0]).name)
    }

    @Test
    fun `up to date does nothing`() {
        releases.publish("2026.11.23")

        assertEquals(YtDlpUpdateResult.UpToDate("2026.11.23"), updater().update("2026.11.23"))

        assertEquals(emptyList(), releases.downloads)
        assertTrue(!Files.exists(storeDir))
    }

    @Test
    fun `an older latest release is not installed`() {
        releases.publish("2026.11.23")

        assertEquals(YtDlpUpdateResult.UpToDate("2026.11.30"), updater().update("2026.11.30"))
        assertEquals(emptyList(), releases.downloads)
    }

    @Test
    fun `unknown current version installs the latest`() {
        releases.publish("2026.11.23")

        assertEquals(YtDlpUpdateResult.Updated("2026.11.23"), updater().update(null))
    }

    @Test
    fun `old version folders are removed`() {
        installPrevious()
        releases.publish("2026.12.01")

        assertEquals(YtDlpUpdateResult.Updated("2026.12.01"), updater().update("2026.11.23"))

        assertEquals(setOf("current.txt", "2026.12.01"), storeEntries())
    }

    @Test
    fun `a damaged download changes nothing`() {
        installPrevious()
        val before = snapshot(storeDir)
        releases.publish("2026.12.01", sums = "${"ab".repeat(32)}  yt-dlp_macos.zip\n")

        assertEquals(YtDlpUpdateResult.Failed("the download was damaged"), updater().update("2026.11.23"))
        assertPreviousStillInUse(before)
        assertEquals(emptyList(), commands)
    }

    @Test
    fun `a release without our file changes nothing`() {
        installPrevious()
        val before = snapshot(storeDir)
        releases.publish("2026.12.01", sums = "${"ab".repeat(32)}  yt-dlp_linux.zip\n")

        assertEquals(YtDlpUpdateResult.Failed("the release has no yt-dlp_macos.zip"), updater().update("2026.11.23"))
        assertPreviousStillInUse(before)
    }

    @Test
    fun `a new copy that doesn't start changes nothing`() {
        installPrevious()
        val before = snapshot(storeDir)
        releases.publish("2026.12.01")

        for (answer in listOf<(Path) -> ProcessResult>(
            { ProcessResult(1, "Traceback (most recent call last):") },
            { ProcessResult(null, "") },
            { ProcessResult(0, "2026.11.23\n") }, // not the version we downloaded
            { throw IOException("Permission denied") },
        )) {
            runAnswer = answer
            assertEquals(YtDlpUpdateResult.Failed("the new version didn't start"), updater().update("2026.11.23"))
            assertPreviousStillInUse(before)
        }
    }

    @Test
    fun `a network failure changes nothing`() {
        installPrevious()
        val before = snapshot(storeDir)

        releases.latest = { throw IOException("connection reset") }
        assertEquals(YtDlpUpdateResult.Failed("couldn't reach GitHub: connection reset"), updater().update("2026.11.23"))
        assertPreviousStillInUse(before)

        releases.latest = { "2026.12.01" }
        releases.files["2026.12.01/SHA2-256SUMS"] = { "${"ab".repeat(32)}  yt-dlp_macos.zip\n".toByteArray() }
        releases.files["2026.12.01/yt-dlp_macos.zip"] = { throw IOException("connection reset") }
        assertEquals(YtDlpUpdateResult.Failed("couldn't download it: connection reset"), updater().update("2026.11.23"))
        assertPreviousStillInUse(before)
    }

    @Test
    fun `an unreadable checksum file fails cleanly`() {
        installPrevious()
        val before = snapshot(storeDir)
        releases.publish("2026.12.01")
        releases.files["2026.12.01/SHA2-256SUMS"] = { byteArrayOf(0xC3.toByte(), 0x28, 0xFF.toByte()) } // not UTF-8

        val result = updater().update("2026.11.23")
        assertTrue(result is YtDlpUpdateResult.Failed && result.reason.startsWith("couldn't download it"), "$result")
        assertPreviousStillInUse(before)
    }

    @Test
    fun `a failure when yt-dlp was already broken doesn't claim it still works`() {
        releases.latest = { throw IOException("connection reset") }

        assertEquals(
            YtDlpUpdateResult.Failed("couldn't reach GitHub: connection reset", previousStillWorks = false),
            updater().update(null),
        )
    }

    @Test
    fun `reinstalling the version in use goes into a new folder`() {
        installPrevious()
        releases.latest = { "2026.11.23" }
        val inUse = storeDir.resolve("2026.11.23")
        // The check after the first run said broken (e.g. it timed out), so the version in use is unknown.
        runAnswer = { launcher ->
            assertEquals("yt-dlp 2026.11.23", inUse.resolve("yt-dlp_macos").readText(), "copy in use untouched while installing")
            ProcessResult(0, launcher.readText().removePrefix("yt-dlp ") + "\n")
        }

        assertEquals(YtDlpUpdateResult.Updated("2026.11.23"), updater().update(null))

        assertEquals(InstalledYtDlp("2026.11.23", storeDir.resolve("2026.11.23-1")), store.installed(HostOs.MAC))
        assertEquals(setOf("current.txt", "2026.11.23-1"), storeEntries())
    }

    @Test
    fun `a strange release name is refused`() {
        installPrevious()
        val before = snapshot(storeDir)
        releases.latest = { "../../evil" }

        assertEquals(YtDlpUpdateResult.Failed("unexpected release name \"../../evil\""), updater().update("2026.11.23"))
        assertEquals(emptyList(), releases.downloads)
        assertPreviousStillInUse(before)
    }

    @Test
    fun `a zip entry outside its folder is refused`() {
        installPrevious()
        val before = snapshot(storeDir)
        releases.publish("2026.12.01", zip = buildZip("2026.12.01", HostOs.MAC, mapOf("../../evil.txt" to "x")))

        assertEquals(YtDlpUpdateResult.Failed("couldn't unpack it"), updater().update("2026.11.23"))
        assertPreviousStillInUse(before)
        assertTrue(!Files.exists(appData.resolve("evil.txt")) && !Files.exists(storeDir.resolve("evil.txt")))
    }
}
