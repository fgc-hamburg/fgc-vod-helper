package de.fgchamburg.vodhelper.core.startgg

import de.fgchamburg.vodhelper.core.project.MatchDetails
import de.fgchamburg.vodhelper.core.project.StartggSet

/** "Tournament – Event", blank parts left out. */
internal fun EventNode.displayName(): String =
    listOfNotNull(tournament?.name, name).filter { it.isNotBlank() }.joinToString(" – ")

internal fun VideogameNode?.gameName(): String =
    this?.displayName?.takeIf { it.isNotBlank() } ?: this?.name ?: ""

/** Character id (as text) → name. */
internal fun VideogameNode?.characterNames(): Map<String, String> =
    this?.characters.orEmpty().filterNotNull().mapNotNull { c ->
        val id = c.id?.content ?: return@mapNotNull null
        val name = c.name ?: return@mapNotNull null
        id to name
    }.toMap()

/** Player 1 and 2 are the first two slots; their characters come from the games' picks, in game order. */
internal fun SetNode.toStartggSet(game: String, characters: Map<String, String>): StartggSet {
    val entrant1 = slots?.getOrNull(0)?.entrant
    val entrant2 = slots?.getOrNull(1)?.entrant
    val orderedGames = games.orEmpty().filterNotNull().sortedWith(compareBy(nullsLast()) { it.orderNum })
    fun picks(entrant: EntrantNode?): String {
        val entrantId = entrant?.id?.content ?: return ""
        return orderedGames.flatMap { it.selections.orEmpty().filterNotNull() }
            .filter { it.entrant?.id?.content == entrantId }
            .mapNotNull { pick -> pick.selectionValue?.let { characters[it.toString()] } }
            .distinct()
            .joinToString(", ")
    }
    return StartggSet(
        id = id.content,
        details = MatchDetails(
            game = game,
            round = fullRoundText ?: "",
            player1 = entrant1?.name ?: "",
            player2 = entrant2?.name ?: "",
            characters1 = picks(entrant1),
            characters2 = picks(entrant2),
        ),
    )
}
