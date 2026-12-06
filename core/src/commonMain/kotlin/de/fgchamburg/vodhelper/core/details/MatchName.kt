package de.fgchamburg.vodhelper.core.details

import de.fgchamburg.vodhelper.core.project.MatchDetails

/** A match's name, built only from its details, e.g. "Winners Final – Alice (Ryu) vs Bob (Ken)". */
object MatchName {
    /** Null when round and both players are blank (no details yet). The game isn't in the name: one game per event. */
    fun of(details: MatchDetails): String? {
        val round = details.round.trim()
        if (round.isEmpty() && details.player1.isBlank() && details.player2.isBlank()) return null
        val players = player(details.player1, details.characters1) + " vs " + player(details.player2, details.characters2)
        return if (round.isEmpty()) players else "$round – $players"
    }

    /** "Ryu, Ken" / "Ryu/Ken" / " Ryu / " → "Ryu/Ken" / "Ryu/Ken" / "Ryu". */
    fun characters(text: String): String = text.split('/', ',').map { it.trim() }.filter { it.isNotEmpty() }.joinToString("/")

    private fun player(name: String, characters: String): String {
        val shown = name.trim().ifEmpty { "?" }
        val chars = characters(characters)
        return if (chars.isEmpty()) shown else "$shown ($chars)"
    }
}
