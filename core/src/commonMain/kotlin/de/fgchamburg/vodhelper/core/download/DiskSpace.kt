package de.fgchamburg.vodhelper.core.download

/** Free space on a folder's disk. Tests use a fake. */
fun interface DiskSpace {
    /** Bytes this app can still write to the disk holding [folder]. */
    fun freeBytes(folder: String): Long
}
