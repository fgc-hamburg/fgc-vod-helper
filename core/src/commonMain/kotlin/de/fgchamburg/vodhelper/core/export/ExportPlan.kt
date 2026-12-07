package de.fgchamburg.vodhelper.core.export

import de.fgchamburg.vodhelper.core.description.Description
import de.fgchamburg.vodhelper.core.description.DescriptionBuilder
import de.fgchamburg.vodhelper.core.marking.MarkMessages
import de.fgchamburg.vodhelper.core.project.AudioSettings
import de.fgchamburg.vodhelper.core.project.DownloadState
import de.fgchamburg.vodhelper.core.project.Project
import de.fgchamburg.vodhelper.core.project.VideoSettings
import de.fgchamburg.vodhelper.core.project.Vod

/**
 * One match to cut from [file] (relative to the project folder). [startMicros] is the keyframe it starts at;
 * [endMicros] the keyframe the next part starts at, or null to run to the file's end. [cutMicros] is the length
 * of the cut (to the file's end when [endMicros] is null). [reencode]: the VOD's video settings differ from the export's, so its video is re-encoded.
 */
data class ExportSegment(
    val number: Int,
    val vodId: String,
    val file: String,
    val startMicros: Long,
    val endMicros: Long?,
    val cutMicros: Long,
    val reencode: Boolean,
)

/** What an export writes: [segments] in video order, with [video] and [audio] settings. */
data class ExportPlan(
    val segments: List<ExportSegment>,
    val video: VideoSettings,
    val audio: AudioSettings,
    /** VODs whose matches are re-encoded, in project order. */
    val reencodedVods: List<String>,
    val description: Description,
) {
    /** The cuts' total, for progress. A match to the end of its VOD counts to the file's end here; the export checks its picture's length. */
    val cutMicros: Long get() = segments.sumOf { it.cutMicros }
}

sealed interface PlanResult {
    data class Ready(val plan: ExportPlan) : PlanResult

    data class Refused(val message: String) : PlanResult
}

/** Turns a project into an [ExportPlan]. Pure: the same project and keyframes always give the same plan. */
object ExportPlanner {
    /** The only video codec exports are written in (MP4 with H.264, as Twitch gives it). */
    const val VIDEO_CODEC = "h264"

    /**
     * [keyframes] gives a downloaded VOD's keyframe times in µs, ascending (`KeyframeCache`); null when they
     * can't be read. The matches are exactly the description's chapters, so the video and its chapters agree.
     */
    fun plan(project: Project, keyframes: (Vod) -> List<Long>?): PlanResult {
        val description = DescriptionBuilder.build(project)
        if (description.chapters.isEmpty()) return PlanResult.Refused(ExportMessages.NOTHING_TO_EXPORT)
        val matches = description.chapters.map { project.matches[it.number - 1] }
        val used = project.vods.filter { vod -> matches.any { it.start.vodId == vod.id } }
        if (used.any { it.download != DownloadState.DONE || it.localFile == null || it.media?.video == null || it.media.audio == null }) {
            return PlanResult.Refused(ExportMessages.NOT_DOWNLOADED)
        }
        val lists = used.associate { vod ->
            vod.id to (keyframes(vod)?.takeIf { it.isNotEmpty() } ?: return PlanResult.Refused(MarkMessages.cutPointsUnreadable(project.vods.indexOf(vod))))
        }
        val cuts = description.chapters.zip(matches).map { (chapter, match) ->
            val vod = used.first { it.id == match.start.vodId }
            val list = lists.getValue(vod.id)
            val duration = vod.media!!.durationMillis
            val start = keyframeIn(list, match.start.millis)
                ?: list.first().takeIf { match.start.millis == 0L }
                ?: return PlanResult.Refused(ExportMessages.notACutPoint(chapter.number))
            val end = keyframeIn(list, match.end.millis)
            if (end == null && match.end.millis != duration) return PlanResult.Refused(ExportMessages.notACutPoint(chapter.number))
            if (end != null && end <= start) return PlanResult.Refused(ExportMessages.notACutPoint(chapter.number))
            Triple(chapter, vod, start to end)
        }
        // The settings covering the most match time win; on a tie the ones used first (grouping keeps first-use order).
        fun <T> majority(of: (Vod) -> T): T = cuts.groupBy { of(it.second) }
            .maxBy { (_, group) -> group.sumOf { it.first.lengthMillis } }.key
        val video = majority { it.media!!.video!! }
        val audio = majority { it.media!!.audio!! }
        if (video.codec != VIDEO_CODEC) return PlanResult.Refused(ExportMessages.unsupportedVideo(video.codec))
        val segments = cuts.map { (chapter, vod, points) ->
            val (start, end) = points
            ExportSegment(
                number = chapter.number,
                vodId = vod.id,
                file = vod.localFile!!,
                startMicros = start,
                endMicros = end,
                cutMicros = (end ?: (vod.media!!.durationMillis * 1000)) - start,
                reencode = vod.media!!.video != video,
            )
        }
        val reencoded = used.filter { it.media!!.video != video }.map { it.id }
        return PlanResult.Ready(ExportPlan(segments, video, audio, reencoded, description))
    }

    /** Why [project] can't be exported yet, shown before the user starts; null when it can be tried. */
    fun blocker(project: Project): String? {
        val chapters = DescriptionBuilder.build(project).chapters
        if (chapters.isEmpty()) return ExportMessages.NOTHING_TO_EXPORT
        val used = chapters.map { project.matches[it.number - 1].start.vodId }.toSet()
        return ExportMessages.NOT_DOWNLOADED.takeIf { project.vods.any { it.id in used && it.download != DownloadState.DONE } }
    }

    /** The keyframe whose time, rounded down to the millisecond, is [millis]: the one a stored mark stands for. */
    private fun keyframeIn(list: List<Long>, millis: Long): Long? = list.firstOrNull { it.floorDiv(1000L) == millis }
}
