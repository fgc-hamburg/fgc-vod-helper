package de.fgchamburg.vodhelper.core.marking

/**
 * Where one VOD can be cut without re-encoding: its start, each keyframe and its end, in whole milliseconds
 * from the VOD's start. A keyframe's millisecond is its time rounded down, so export finds the keyframe again
 * as the one inside that millisecond.
 */
class CutPoints(durationMillis: Long, keyframeMicros: List<Long>) {
    private val duration = durationMillis.coerceAtLeast(0)

    /** Ascending and distinct; always starts with 0 and ends with the VOD's length. */
    val millis: List<Long> = (listOf(0L, duration) + keyframeMicros.map { it.floorDiv(1000L) }.filter { it in 0..duration })
        .distinct()
        .sorted()

    /** The last cut point at or before [offsetMillis]. */
    fun atOrBefore(offsetMillis: Long): Long {
        val offset = offsetMillis.coerceIn(0, duration)
        return millis[millis.binarySearch(offset).let { if (it >= 0) it else -it - 2 }]
    }

    /** The first cut point at or after [offsetMillis]. */
    fun atOrAfter(offsetMillis: Long): Long {
        val offset = offsetMillis.coerceIn(0, duration)
        return millis[millis.binarySearch(offset).let { if (it >= 0) it else -it - 1 }]
    }
}
