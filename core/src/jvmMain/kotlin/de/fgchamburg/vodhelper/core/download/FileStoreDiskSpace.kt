package de.fgchamburg.vodhelper.core.download

import java.nio.file.Files
import java.nio.file.Path

/** Free space from the file system. Throws IOException if [freeBytes]'s folder can't be read. */
object FileStoreDiskSpace : DiskSpace {
    override fun freeBytes(folder: String): Long = Files.getFileStore(Path.of(folder)).usableSpace
}
