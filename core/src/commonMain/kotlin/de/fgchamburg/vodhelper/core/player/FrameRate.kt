package de.fgchamburg.vodhelper.core.player

/** A video's frames per second as the fraction [num]/[den], e.g. 30000/1001. Frame 0 starts at 0 ms. */
data class FrameRate(val num: Long, val den: Long) {
    /** The frame on screen at [offsetMillis]: the last frame that starts at or before it. */
    fun frameAt(offsetMillis: Long): Long = (offsetMillis * num).floorDiv(1000 * den)

    /**
     * The first whole millisecond at or after frame [index] starts. A player shows the frame that started at or
     * before the time it is sent to, so the millisecond before (rounding down) would still show the previous frame.
     */
    fun frameStart(index: Long): Long = -(-index * 1000 * den).floorDiv(num)

    companion object {
        /** Used when the file's frame rate isn't known. */
        val DEFAULT = FrameRate(30, 1)

        /** "60/1" or "30000/1001" as ffprobe gives it; null when it isn't a positive fraction. */
        fun parse(text: String): FrameRate? {
            val parts = text.split('/')
            if (parts.size != 2) return null
            val num = parts[0].toLongOrNull() ?: return null
            val den = parts[1].toLongOrNull() ?: return null
            if (num <= 0 || den <= 0) return null
            return FrameRate(num, den)
        }
    }
}
