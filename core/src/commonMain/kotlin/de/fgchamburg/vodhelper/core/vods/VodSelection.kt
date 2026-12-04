package de.fgchamburg.vodhelper.core.vods

import de.fgchamburg.vodhelper.core.project.Project
import de.fgchamburg.vodhelper.core.project.Vod

/** A VOD and how many match marks start or end on it. */
data class VodMarks(val vod: Vod, val marks: Int)

/** Picking the VODs of one event. */
object VodSelection {
    /** By broadcast start (compared as times), then by video ID. Unreadable starts go last. */
    fun ordered(vods: List<Vod>): List<Vod> =
        vods.sortedWith(compareBy<Vod> { VodExpiry.startEpochSeconds(it.broadcastStart) ?: Long.MAX_VALUE }.thenBy { it.id })

    fun marksOn(project: Project, vodId: String): Int =
        project.matches.count { it.start.vodId == vodId || it.end.vodId == vodId }

    /** VODs in [project] that are not in [pickedIds] and have match marks, in project order. */
    fun removalsWithMarks(project: Project, pickedIds: Set<String>): List<VodMarks> =
        project.vods.filter { it.id !in pickedIds }
            .map { VodMarks(it, marksOn(project, it.id)) }
            .filter { it.marks > 0 }

    /**
     * The project with [picked] as its VODs, in broadcast order. VODs it already had keep their download
     * state; their details come from [picked], which is fresh from Twitch. Marks on removed VODs are removed.
     */
    fun save(project: Project, picked: List<Vod>): Project {
        val existing = project.vods.associateBy { it.id }
        val vods = ordered(picked).map { vod ->
            existing[vod.id]?.let { old -> vod.copy(localFile = old.localFile, download = old.download) } ?: vod
        }
        val ids = vods.map { it.id }.toSet()
        val matches = project.matches.filter { it.start.vodId in ids && it.end.vodId in ids }
        return project.copy(vods = vods, matches = matches)
    }
}
