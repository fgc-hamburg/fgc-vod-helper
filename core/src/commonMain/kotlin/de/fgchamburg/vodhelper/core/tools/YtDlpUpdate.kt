package de.fgchamburg.vodhelper.core.tools

/** How "Check for update" ended. */
sealed interface YtDlpUpdateResult {
    data class UpToDate(val version: String) : YtDlpUpdateResult
    data class Updated(val version: String) : YtDlpUpdateResult

    /** Nothing changed. [previousStillWorks] is false when yt-dlp was already missing or broken. */
    data class Failed(val reason: String, val previousStillWorks: Boolean = true) : YtDlpUpdateResult
}

/** What Settings shows next to "Check for update". */
sealed interface YtDlpUpdateState {
    data object Idle : YtDlpUpdateState
    data object Working : YtDlpUpdateState
    data class Done(val result: YtDlpUpdateResult) : YtDlpUpdateState
}
