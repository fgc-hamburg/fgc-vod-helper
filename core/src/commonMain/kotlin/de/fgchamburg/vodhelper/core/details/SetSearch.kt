package de.fgchamburg.vodhelper.core.details

import de.fgchamburg.vodhelper.core.project.Match
import de.fgchamburg.vodhelper.core.project.StartggSet

/** Searching the event's start.gg matches when picking one for a marked match. */
object SetSearch {
    /** Sets where every word of [query] is in the round or a player's name, ignoring case; start.gg's order kept. */
    fun filter(sets: List<StartggSet>, query: String): List<StartggSet> {
        val words = query.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return sets.filter { set ->
            val text = with(set.details) { listOf(round, player1, player2) }.map { it.lowercase() }
            words.all { word -> text.any { it.contains(word) } }
        }
    }

    /** Number (index + 1) of the first match other than [exceptIndex] that uses [setId], or null. */
    fun usedBy(matches: List<Match>, setId: String, exceptIndex: Int): Int? =
        matches.indices.firstOrNull { it != exceptIndex && matches[it].startggSetId == setId }?.let { it + 1 }
}
