package de.fgchamburg.vodhelper.core.details

import de.fgchamburg.vodhelper.core.project.MatchField

/** Plain-language texts for a match's details in the editor, shown to the user. */
object DetailsMessages {
    const val DETAILS = "Details"
    const val DONE = "Done"
    const val FIELDS_HEADING = "Match details"
    const val PICK_HEADING = "Pick the match from start.gg"
    const val SEARCH_LABEL = "Search by player or round"
    const val NO_EVENT = "Link a start.gg event in the project to pick matches from it. You can still type the details here."
    const val NO_RESULTS = "No start.gg match fits this search."
    const val PICKED_HERE = "Picked for this match"
    const val TYPED_HINT = "Typed by hand: kept when start.gg is refreshed"

    fun heading(number: Int) = "Match $number"

    fun label(field: MatchField) = when (field) {
        MatchField.GAME -> "Game"
        MatchField.ROUND -> "Round"
        MatchField.PLAYER1 -> "Player 1"
        MatchField.CHARACTERS1 -> "Player 1's characters"
        MatchField.PLAYER2 -> "Player 2"
        MatchField.CHARACTERS2 -> "Player 2's characters"
    }

    fun usedFor(number: Int) = "Used for match $number"

    /** "Missing: round, player 2's characters"; null when nothing is missing. */
    fun missing(fields: List<MatchField>): String? =
        if (fields.isEmpty()) null else "Missing: " + fields.joinToString(", ") { label(it).replaceFirstChar { c -> c.lowercaseChar() } }
}
