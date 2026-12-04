package de.fgchamburg.vodhelper.core.tools

/** How "Check for update" ended. */
sealed interface YtDlpUpdateResult {
    data class UpToDate(val version: String) : YtDlpUpdateResult
    data class Updated(val version: String) : YtDlpUpdateResult

    /** Nothing changed; the copy in use before still is. */
    data class Failed(val reason: String) : YtDlpUpdateResult
}

/** What Settings shows next to "Check for update". */
sealed interface YtDlpUpdateState {
    data object Idle : YtDlpUpdateState
    data object Working : YtDlpUpdateState
    data class Done(val result: YtDlpUpdateResult) : YtDlpUpdateState
}
