package de.fgchamburg.vodhelper.core.startgg

/** Plain-language texts for connecting start.gg, shown to the user. */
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
}
