package de.fgchamburg.vodhelper.core.startgg

import de.fgchamburg.vodhelper.core.project.MatchDetails

/** Plain-language texts for connecting start.gg and loading an event's matches, shown to the user. */
object StartggMessages {
    const val INTRO = "The app reads each match's round, players and characters from start.gg. " +
        "For that it needs a personal token from your start.gg account."
    const val STEPS = "Open your start.gg developer settings, click \"Create new token\", " +
        "give it any description, then copy the token and paste it here."
    const val OPEN_TOKEN_PAGE = "Open start.gg developer settings"
    const val TOKEN_LABEL = "start.gg token"
    const val CONNECT = "Connect"
    const val CHECKING = "Checking the token with start.gg…"
    const val CANCEL = "Cancel"
    const val DONE = "Done"
    const val REJECTED = "start.gg didn't accept this token. Check that you copied all of it, or create a new one."
    const val OFFLINE = "Couldn't reach start.gg. Check your internet connection and try again."

    fun connected(name: String) = "Connected as $name"
    fun failed(reason: String) = "Couldn't check the token with start.gg: $reason"
    fun saveFailed(reason: String) = "start.gg accepted the token, but it couldn't be saved: $reason"

    // Linking an event in a project.
    const val EVENT_SECTION = "start.gg event"
    const val EVENT_INTRO = "Paste the link to the start.gg event you streamed. " +
        "The app loads its matches with round, players and characters, and keeps a copy in the project."
    const val EVENT_LINK_LABEL = "start.gg event link"
    const val EVENT_LINK_EXAMPLE = "https://www.start.gg/tournament/…/event/…"
    const val LOAD_MATCHES = "Load matches"
    const val REFRESH = "Refresh"
    const val REFRESH_HINT = "Refresh loads the matches again when organizers fix results. Your match marks stay as they are."
    const val LOADING_MATCHES = "Loading matches from start.gg…"
    const val NOT_AN_EVENT_LINK = "This isn't a start.gg event link. Open the event on start.gg and copy the link " +
        "from the address bar. It looks like https://www.start.gg/tournament/…/event/…"
    const val NOT_CONNECTED = "Connect start.gg in Settings first, then load the matches."
    const val TOKEN_LOST = "start.gg doesn't accept your token any more. Reconnect start.gg in Settings, then try again."
    const val EVENT_NOT_FOUND = "start.gg has no event at this link. Check the link and try again."
    const val LOAD_OFFLINE = "Couldn't reach start.gg. Check your internet connection and try again. " +
        "Matches loaded before are kept."
    const val NO_MATCHES = "start.gg has no matches for this event yet."

    fun loadFailed(reason: String) = "Couldn't load the matches from start.gg: $reason"

    fun matchCount(count: Int, game: String): String =
        (if (count == 1) "1 match" else "$count matches") + if (game.isBlank()) "" else " · $game"

    /** e.g. "Winners Final – Alice (Ryu, Ken) vs Bob (Ken)". */
    fun matchTitle(details: MatchDetails): String {
        fun side(name: String, characters: String) =
            player(name) + if (characters.isBlank()) "" else " ($characters)"
        val players = side(details.player1, details.characters1) + " vs " + side(details.player2, details.characters2)
        return if (details.round.isBlank()) players else "${details.round} – $players"
    }

    /** Says whose characters start.gg doesn't have, or null when both players' are reported. */
    fun missingCharacters(details: MatchDetails): String? {
        val missing1 = details.characters1.isBlank()
        val missing2 = details.characters2.isBlank()
        return when {
            missing1 && missing2 -> "No characters reported"
            missing1 -> "No character reported for ${player(details.player1)}"
            missing2 -> "No character reported for ${player(details.player2)}"
            else -> null
        }
    }

    private fun player(name: String) = name.ifBlank { "?" }
}
