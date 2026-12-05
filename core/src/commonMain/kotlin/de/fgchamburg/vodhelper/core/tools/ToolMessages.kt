package de.fgchamburg.vodhelper.core.tools

/** Plain-language texts about tool problems, shown to the user. */
object ToolMessages {
    const val FIX = "Reinstall the app to fix this."

    fun describe(status: ToolStatus): String = when (status) {
        is ToolStatus.Ready -> status.version
        is ToolStatus.Missing -> "Missing. $FIX"
        is ToolStatus.Broken -> "Doesn't work (${status.detail}). $FIX"
    }

    fun stepBlocked(tool: VideoTool, status: ToolStatus): String = when (status) {
        is ToolStatus.Ready -> throw IllegalArgumentException("${tool.label} is ready, so nothing is blocked")
        is ToolStatus.Missing -> "Can't continue: ${tool.label} is missing. $FIX"
        is ToolStatus.Broken -> "Can't continue: ${tool.label} doesn't work (${status.detail}). $FIX"
    }

    fun summaryLines(report: VideoToolsReport): List<String> =
        report.statuses.map { (tool, status) -> "${tool.label}: ${describe(status)}" }

    const val CHECK_FOR_UPDATE = "Check for update"
    const val WHY_UPDATE = "Downloads from Twitch stopped working? A newer yt-dlp usually fixes it."
    const val CHECKING_FOR_UPDATE = "Looking for a newer yt-dlp…"
    /** A [YtDlpUpdateResult.Failed] reason, so no final period. */
    const val UPDATE_WHILE_DOWNLOADING = "VODs are downloading. Pause them or wait until they finish, then try again"
    const val OUTDATED_HINT =
        "This usually means yt-dlp is out of date. Open Settings and click \"$CHECK_FOR_UPDATE\", then try again."

    fun updateResult(result: YtDlpUpdateResult): String = when (result) {
        is YtDlpUpdateResult.UpToDate -> "yt-dlp is up to date (${result.version})."
        is YtDlpUpdateResult.Updated -> "Updated yt-dlp to ${result.version}. Downloads use the new version now."
        is YtDlpUpdateResult.Failed ->
            "Couldn't update yt-dlp (${result.reason})." + if (result.previousStillWorks) " The current version still works." else ""
    }

    /** For the download step: [reason] in plain words, plus the update hint when yt-dlp's [output] looks outdated. */
    fun downloadFailed(reason: String, output: String): String =
        "Download failed: $reason." + if (YtDlpErrors.looksOutdated(output)) " $OUTDATED_HINT" else ""
}
