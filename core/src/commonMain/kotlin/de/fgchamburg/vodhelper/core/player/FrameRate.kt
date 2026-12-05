package de.fgchamburg.vodhelper.core.player

/** A video's frames per second as the fraction [num]/[den], e.g. 30000/1001. Frame 0 starts at 0 ms. */
data class FrameRate(val num: Long, val den: Long) {
    /** The frame on screen during the millisecond starting at [offsetMillis]: the last frame that starts before its end. */
    fun frameAt(offsetMillis: Long): Long = ((offsetMillis + 1) * num - 1).floorDiv(1000 * den)

    /** The whole millisecond at or before frame [index] starts, so seeking there shows that frame. */
    fun frameStart(index: Long): Long = (index * 1000 * den).floorDiv(num)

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
