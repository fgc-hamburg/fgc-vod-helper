package de.fgchamburg.vodhelper.core.youtube

sealed interface YoutubeSignInState {
    data object Starting : YoutubeSignInState

    /** The Google sign-in page is open in the browser at [consentUrl]. */
    data class WaitingForBrowser(val consentUrl: String) : YoutubeSignInState
    data class Connected(val accountName: String) : YoutubeSignInState

    /** [message] is ready to show. */
    data class Failed(val message: String) : YoutubeSignInState
}
