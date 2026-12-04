package de.fgchamburg.vodhelper.core.youtube

/** Plain-language texts for the YouTube sign-in, shown to the user. */
object YoutubeMessages {
    const val STARTING = "Opening Google sign-in…"
    const val INSTRUCTIONS =
        "Sign in with Google in your browser and allow access to your YouTube channel. " +
            "When it's done, come back here."
    const val OPEN_BROWSER = "Open Google sign-in again"
    const val WAITING = "Waiting for you to finish in the browser…"
    const val TRY_AGAIN = "Try again"
    const val CANCEL = "Cancel"
    const val DONE = "Done"
    const val OFFLINE = "Couldn't reach Google. Check your internet connection and try again."
    const val DENIED = "The sign-in was cancelled or declined on Google."
    const val NO_CHANNEL = "this Google account has no YouTube channel"
    const val BROWSER_DONE_TITLE = "You're signed in"
    const val BROWSER_DONE = "You can close this tab and go back to FGC VOD Helper."
    const val BROWSER_FAILED = "The sign-in didn't work. Go back to FGC VOD Helper to try again."

    fun connected(name: String) = "Connected as $name"
    fun failed(reason: String) = "Couldn't connect to YouTube: $reason"
}
