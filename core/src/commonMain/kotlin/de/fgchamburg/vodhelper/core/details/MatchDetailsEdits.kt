package de.fgchamburg.vodhelper.core.details

import de.fgchamburg.vodhelper.core.marking.MarkState
import de.fgchamburg.vodhelper.core.project.Match
import de.fgchamburg.vodhelper.core.project.MatchDetails
import de.fgchamburg.vodhelper.core.project.MatchField
import de.fgchamburg.vodhelper.core.project.StartggEvent
import de.fgchamburg.vodhelper.core.project.StartggSet
import de.fgchamburg.vodhelper.core.project.get
import de.fgchamburg.vodhelper.core.project.with

/** The rules for changing a match's details: typed by hand, picked from start.gg, refreshed from start.gg. */
object MatchDetailsEdits {
    /** Sets [field] and remembers it was typed by hand, so a refresh keeps it. */
    fun typed(match: Match, field: MatchField, value: String): Match =
        match.copy(details = match.details.with(field, value), edited = (match.edited + field).distinct().sortedBy { it.ordinal })

    /** Takes every field from [set]; earlier hand changes are dropped, since the user chose start.gg's values. */
    fun picked(match: Match, set: StartggSet): Match = match.copy(details = set.details, startggSetId = set.id, edited = emptyList())

    /**
     * Every match whose set is in [event] takes the reloaded value of each field not typed by hand. Matches without
     * a set, or whose set isn't in the event, stay as they are. Order and positions never change.
     */
    fun refreshed(matches: List<Match>, event: StartggEvent): List<Match> {
        val sets = event.sets.associateBy { it.id }
        return matches.map { match ->
            val set = match.startggSetId?.let { sets[it] } ?: return@map match
            val details = MatchField.entries.fold(match.details) { d, field ->
                if (field in match.edited) d else d.with(field, set.details.get(field))
            }
            match.copy(details = details)
        }
    }

    /** The blank fields, in [MatchField] order. */
    fun missing(details: MatchDetails): List<MatchField> = MatchField.entries.filter { details.get(it).isBlank() }
}

/**
 * Types [value] into [field] of match [index]. Typing on in the same field of the same match stays one undo step.
 * An out-of-range index or the current value changes nothing.
 */
fun MarkState.typed(index: Int, field: MatchField, value: String): MarkState {
    val match = matches.getOrNull(index) ?: return this
    if (match.details.get(field) == value) return this
    val edit = index to field
    return copy(
        matches = matches.toMutableList().also { it[index] = MatchDetailsEdits.typed(match, field, value) },
        undo = if (lastEdit == edit) undo else undo + listOf(matches),
        message = null,
        lastEdit = edit,
    )
}

/** Picks [set] for match [index] as one undo step. An out-of-range index or a match it doesn't change changes nothing. */
fun MarkState.picked(index: Int, set: StartggSet): MarkState {
    val match = matches.getOrNull(index) ?: return this
    val picked = MatchDetailsEdits.picked(match, set)
    if (picked == match) return this
    return copy(
        matches = matches.toMutableList().also { it[index] = picked },
        undo = undo + listOf(matches),
        message = null,
        lastEdit = null,
    )
}
