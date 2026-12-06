package de.fgchamburg.vodhelper.core.download

import de.fgchamburg.vodhelper.core.tools.ProcessResult
import de.fgchamburg.vodhelper.core.tools.ProcessRunner
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeBytes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration

class KeyframeCacheTest {
    private val project: Path = Files.createTempDirectory("keyframe-cache")

    @Test
    fun `writes and reads back the keyframes`() {
        KeyframeCache.write(project, "2301", listOf(0, 1_000_000, 2_000_000))

        assertEquals(listOf(0L, 1_000_000L, 2_000_000L), KeyframeCache.read(project, "2301"))
    }

    @Test
    fun `one number per line in microseconds`() {
        KeyframeCache.write(project, "2301", listOf(0, 1_000_000, 2_000_000))

        assertEquals(project.resolve("cache").resolve("2301.keyframes.txt"), KeyframeCache.file(project, "2301"))
        assertEquals("0\n1000000\n2000000\n", KeyframeCache.file(project, "2301").readText())
    }

    @Test
    fun `a missing or unreadable cache reads as null`() {
        assertNull(KeyframeCache.read(project, "2301"))

        Files.createDirectories(project.resolve("cache"))
        KeyframeCache.file(project, "2301").writeBytes("0\nabc\n".toByteArray())
        assertNull(KeyframeCache.read(project, "2301"))
    }

    private val video: Path = project.resolve("vods").resolve("2301.mp4")
    private val ffprobeCalls = mutableListOf<List<String>>()

    private fun ffprobe(exitCode: Int, vararg lines: String) = object : ProcessRunner {
        override fun run(command: List<String>, timeout: Duration): ProcessResult = error("only streams")
        override fun stream(command: List<String>, onLine: (String) -> Unit): Int {
            ffprobeCalls += command
            lines.forEach(onLine)
            return exitCode
        }
    }

    @Test
    fun `readOrBuild uses the cache without running ffprobe`() {
        KeyframeCache.write(project, "2301", listOf(0, 2_000_000))

        assertEquals(listOf(0L, 2_000_000L), KeyframeCache.readOrBuild(project, "2301", video, "ffprobe", ffprobe(0)))
        assertTrue(ffprobeCalls.isEmpty())
    }

    @Test
    fun `readOrBuild rebuilds a missing cache with ffprobe and keeps it`() {
        val runner = ffprobe(0, "0.000000,K__", "0.033333,___", "2.000500,K__", "1.000000,K__")

        assertEquals(listOf(0L, 1_000_000L, 2_000_500L), KeyframeCache.readOrBuild(project, "2301", video, "/tools/ffprobe", runner))
        assertEquals(listOf(MediaProbe.keyframesCommand("/tools/ffprobe", video.toString())), ffprobeCalls)
        assertEquals(listOf(0L, 1_000_000L, 2_000_500L), KeyframeCache.read(project, "2301"))
    }

    @Test
    fun `readOrBuild gives null when the list can't be rebuilt`() {
        assertNull(KeyframeCache.readOrBuild(project, "2301", video, "ffprobe", ffprobe(1, "0.000000,K__")))
        assertNull(KeyframeCache.readOrBuild(project, "2301", video, "ffprobe", ffprobe(0, "0.033333,___")))
        assertNull(KeyframeCache.readOrBuild(project, "2301", video, null, ffprobe(0, "0.000000,K__")))
        val cannotStart = object : ProcessRunner {
            override fun run(command: List<String>, timeout: Duration): ProcessResult = throw IOException("no such file")
        }
        assertNull(KeyframeCache.readOrBuild(project, "2301", video, "ffprobe", cannotStart))
        assertNull(KeyframeCache.read(project, "2301"))
    }

    @Test
    fun `leaves no temp files behind and replaces an older cache`() {
        KeyframeCache.write(project, "2301", listOf(0, 5))
        KeyframeCache.write(project, "2301", listOf(0, 1_000_000))

        assertEquals(listOf("2301.keyframes.txt"), project.resolve("cache").listDirectoryEntries().map { it.name })
        assertEquals(listOf(0L, 1_000_000L), KeyframeCache.read(project, "2301"))
    }
}
