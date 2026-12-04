package de.fgchamburg.vodhelper.core.startgg

/** What the start.gg connect dialog shows. */
sealed interface StartggConnectState {
    /** Waiting for the user to paste a token. [error] (ready to show) says why the last one wasn't saved. */
    data class Entering(val error: String? = null) : StartggConnectState
    data object Checking : StartggConnectState
    data class Connected(val accountName: String) : StartggConnectState
}
