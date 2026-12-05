package de.fgchamburg.vodhelper.core.download

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertTrue

class FileStoreDiskSpaceTest {
    @Test
    fun `reports free space for a folder`() {
        val folder = Files.createTempDirectory("disk-space")

        assertTrue(FileStoreDiskSpace.freeBytes(folder.toString()) > 0)
    }
}
