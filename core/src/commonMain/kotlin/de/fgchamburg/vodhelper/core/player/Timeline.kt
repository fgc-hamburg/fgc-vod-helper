package de.fgchamburg.vodhelper.core.player

import de.fgchamburg.vodhelper.core.project.DownloadState
import de.fgchamburg.vodhelper.core.project.Vod

/** One downloaded VOD on the timeline. [localFile] is relative to the project folder, as in [Vod.localFile]. */
data class TimelineVod(val vodId: String, val localFile: String, val durationMillis: Long, val frameRate: FrameRate)

/** A place in one VOD: [vodIndex] into [Timeline.vods], [offsetMillis] from that VOD's start. */
data class TimelinePoint(val vodIndex: Int, val offsetMillis: Long)

/** The picked VODs played back to back as one video. Global times run from 0 to [totalMillis]. */
class Timeline(val vods: List<TimelineVod>) {
    init {
        require(vods.isNotEmpty()) { "A timeline needs at least one VOD" }
        require(vods.all { it.durationMillis > 0 }) { "Every VOD on a timeline needs a length" }
    }

    /** Global time where each VOD starts. */
    val starts: List<Long> = vods.runningFold(0L) { start, vod -> start + vod.durationMillis }.dropLast(1)

    /** Global times where one VOD ends and the next starts. */
    val boundaries: List<Long> = starts.drop(1)

    val totalMillis: Long = starts.last() + vods.last().durationMillis

    fun clamp(global: Long): Long = global.coerceIn(0, totalMillis)

    /** A boundary belongs to the VOD starting there; [totalMillis] is the last VOD at its end. */
    fun pointAt(global: Long): TimelinePoint {
        val g = clamp(global)
        val index = starts.indexOfLast { it <= g }
        return TimelinePoint(index, g - starts[index])
    }

    /** The offset is clamped to the VOD's length. */
    fun globalOf(point: TimelinePoint): Long =
        starts[point.vodIndex] + point.offsetMillis.coerceIn(0, vods[point.vodIndex].durationMillis)

    /** Start of the frame on screen at [global] (never after it). */
    fun frameStartAt(global: Long): Long {
        val (i, offset) = pointAt(global)
        val rate = vods[i].frameRate
        return starts[i] + rate.frameStart(rate.frameAt(offset))
    }

    /** Start of the frame after the one at [global], in the next VOD if this one has no more; [global] at the very end. */
    fun nextFrame(global: Long): Long {
        val (i, offset) = pointAt(global)
        val rate = vods[i].frameRate
        val next = rate.frameStart(rate.frameAt(offset) + 1)
        return when {
            next < vods[i].durationMillis -> starts[i] + next
            i + 1 < vods.size -> starts[i + 1]
            else -> clamp(global)
        }
    }

    /** Start of the frame before the one at [global], in the previous VOD at a VOD's first frame; 0 at the very start. */
    fun previousFrame(global: Long): Long {
        val (i, offset) = pointAt(global)
        val rate = vods[i].frameRate
        val frame = rate.frameAt(offset)
        if (frame >= 1) return starts[i] + rate.frameStart(frame - 1)
        if (i == 0) return 0
        val previous = vods[i - 1]
        return starts[i - 1] + previous.frameRate.frameStart(previous.frameRate.frameAt(previous.durationMillis - 1))
    }

    companion object {
        /** Null unless there are VODs and every one is downloaded, with a file and a length. */
        fun of(vods: List<Vod>): Timeline? {
            if (vods.isEmpty()) return null
            val timelineVods = vods.map { vod ->
                val file = vod.localFile
                if (vod.download != DownloadState.DONE || file == null) return null
                val duration = vod.media?.durationMillis ?: vod.lengthMillis
                if (duration <= 0) return null
                val rate = vod.media?.video?.frameRate?.let(FrameRate::parse) ?: FrameRate.DEFAULT
                TimelineVod(vod.id, file, duration, rate)
            }
            return Timeline(timelineVods)
        }
    }
}
