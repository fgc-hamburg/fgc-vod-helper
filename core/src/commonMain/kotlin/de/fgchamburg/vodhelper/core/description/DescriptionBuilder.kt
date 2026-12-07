package de.fgchamburg.vodhelper.core.description

import de.fgchamburg.vodhelper.core.details.MatchName
import de.fgchamburg.vodhelper.core.project.Project

/** One chapter line. [number] is the match's place in `Project.matches` + 1, the "Match N" the editor shows. */
data class Chapter(val number: Int, val startMillis: Long, val lengthMillis: Long, val name: String)

/** [warnings]: why YouTube wouldn't show the chapters; empty when it will. */
data class Description(val text: String, val chapters: List<Chapter>, val warnings: List<String>)

/**
 * The YouTube description: the user's header, a blank line, then one chapter per match with its start in the
 * exported video. Pure, so the same project always gives the same description.
 */
object DescriptionBuilder {
    const val MIN_CHAPTERS = 3
    const val MIN_CHAPTER_MILLIS = 10_000L

    fun build(project: Project): Description {
        val vodIds = project.vods.map { it.id }.toSet()
        var at = 0L
        // The same matches the exporter can cut: inside one picked VOD, ending after they start. Saved positions
        // are already snapped, so the lengths are the exported ones.
        val chapters = project.matches.mapIndexedNotNull { i, match ->
            if (match.start.vodId !in vodIds || match.end.vodId != match.start.vodId) return@mapIndexedNotNull null
            val length = match.end.millis - match.start.millis
            if (length <= 0) return@mapIndexedNotNull null
            Chapter(i + 1, at, length, MatchName.of(match.details) ?: "Match ${i + 1}").also { at += length }
        }
        val header = project.descriptionHeader.replace("\r\n", "\n").replace('\r', '\n').trimEnd()
        val lines = chapters.map { timestamp(it.startMillis) + " " + it.name }
        val parts = listOfNotNull(header.ifBlank { null }, lines.joinToString("\n").ifEmpty { null })
        val text = if (parts.isEmpty()) "" else parts.joinToString("\n\n") + "\n"
        val warnings = buildList {
            if (chapters.size < MIN_CHAPTERS) add(DescriptionMessages.tooFewMatches(chapters.size))
            chapters.filter { it.lengthMillis < MIN_CHAPTER_MILLIS }.forEach { add(DescriptionMessages.tooShort(it.number, it.lengthMillis)) }
        }
        return Description(text, chapters, warnings)
    }

    /** "0:00", "12:34", "59:59", "1:00:00"; whole seconds rounded down, so a chapter never starts after its match. */
    fun timestamp(millis: Long): String {
        val seconds = millis.coerceAtLeast(0) / 1000
        val h = seconds / 3600
        val m = seconds % 3600 / 60
        val s = (seconds % 60).toString().padStart(2, '0')
        return if (h == 0L) "$m:$s" else "$h:${m.toString().padStart(2, '0')}:$s"
    }
}
