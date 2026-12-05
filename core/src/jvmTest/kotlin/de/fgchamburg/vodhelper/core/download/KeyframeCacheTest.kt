package de.fgchamburg.vodhelper.core.download

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeBytes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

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

    @Test
    fun `leaves no temp files behind and replaces an older cache`() {
        KeyframeCache.write(project, "2301", listOf(0, 5))
        KeyframeCache.write(project, "2301", listOf(0, 1_000_000))

        assertEquals(listOf("2301.keyframes.txt"), project.resolve("cache").listDirectoryEntries().map { it.name })
        assertEquals(listOf(0L, 1_000_000L), KeyframeCache.read(project, "2301"))
    }
}
