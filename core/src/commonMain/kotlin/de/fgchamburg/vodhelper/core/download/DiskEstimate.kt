package de.fgchamburg.vodhelper.core.download

import de.fgchamburg.vodhelper.core.project.Vod

/** Estimates the free disk space downloads need, so the app can warn before starting. */
object DiskEstimate {
    /** ≈3 GB per hour at 1080p60 (design, Constraints). */
    const val BYTES_PER_HOUR = 3_000_000_000L

    /** Exact integer math, no overflow for 100 h. */
    fun bytesFor(lengthMillis: Long): Long = lengthMillis * (BYTES_PER_HOUR / 1000) / 3_600

    /**
     * Free space needed to download [vods]; [partialBytes] = bytes already on disk for a VOD id.
     * Adds the largest single estimate because yt-dlp's fixup writes a second copy of the file before replacing it.
     */
    fun needed(vods: List<Vod>, partialBytes: (String) -> Long): Long {
        val left = vods.sumOf { maxOf(0, bytesFor(it.lengthMillis) - partialBytes(it.id)) }
        val largest = vods.maxOfOrNull { bytesFor(it.lengthMillis) } ?: 0
        return left + largest
    }

    fun check(neededBytes: Long, freeBytes: Long): DiskCheck =
        if (neededBytes > freeBytes) DiskCheck.NotEnough(neededBytes, freeBytes) else DiskCheck.Enough
}

sealed interface DiskCheck {
    data object Enough : DiskCheck

    data class NotEnough(val neededBytes: Long, val freeBytes: Long) : DiskCheck
}
