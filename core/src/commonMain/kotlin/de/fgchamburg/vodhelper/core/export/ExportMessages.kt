package de.fgchamburg.vodhelper.core.export

import de.fgchamburg.vodhelper.core.description.DescriptionBuilder
import de.fgchamburg.vodhelper.core.player.PlayerMessages

object ExportMessages {
    const val SECTION = "Export"
    const val TITLE_LABEL = "Video title"
    const val SAVE_LOCALLY = "Save locally"
    const val CHOOSE_FOLDER_TITLE = "Choose where to save the video"
    const val CANCEL = "Cancel"
    const val SHOW_IN_FOLDER = "Show in folder"
    const val PREPARING = "Getting ready…"
    const val JOINING = "Joining the matches…"
    const val CHECKING = "Checking the video…"
    const val CANCELLED = "Export cancelled. Nothing was saved."
    const val TOOLS_CHECKING = "Still checking the video tools. Try again in a moment."

    const val NOTHING_TO_EXPORT = "Mark at least one match in the editor to export a video."
    const val NOT_DOWNLOADED = "Download every VOD with a match before exporting."

    fun cutPointsUnreadable(vodIndex: Int) =
        "Can't find where ${PlayerMessages.vodLabel(vodIndex)} can be cut. Download it again, or check the video tools in Settings."

    fun notACutPoint(matchNumber: Int) =
        "Match $matchNumber doesn't start or end where the video can be cut. Move its edges in the editor, then export again."

    fun unsupportedVideo(codec: String) = "The VODs' video is in the $codec format. Export only handles H.264, the format Twitch uses."

    fun titleHint(projectName: String) = "Also the file name. Leave it empty to use the project name, \u201c$projectName\u201d."

    fun cutting(index: Int, count: Int) = "Cutting match $index of $count…"

    fun step(progress: ExportProgress): String = when (progress) {
        is ExportProgress.Cutting -> cutting(progress.index, progress.count)
        is ExportProgress.Joining -> JOINING
        ExportProgress.Checking -> CHECKING
    }

    /** "Saved Weekly 12.mp4. It is 1:02:03 long, the same as its 12 matches." */
    fun done(fileName: String, lengthMillis: Long, matches: Int) =
        "Saved $fileName. It is ${DescriptionBuilder.timestamp(lengthMillis)} long, the same as its ${matchCount(matches)}."

    fun reencoded(vodIndexes: List<Int>) = when (vodIndexes.size) {
        0 -> null
        1 -> "${PlayerMessages.vodLabel(vodIndexes[0])} has different video settings, so its matches were re-encoded to match the others."
        else -> "${vodIndexes.joinToString(", ") { PlayerMessages.vodLabel(it) }} have different video settings, so their matches were re-encoded to match the others."
    }

    fun wrongLength(actualMillis: Long, expectedMillis: Long) =
        "The exported video is ${DescriptionBuilder.timestamp(actualMillis)} long, but its matches add up to " +
            "${DescriptionBuilder.timestamp(expectedMillis)}, so it wasn't kept. Nothing was saved."

    fun failed(reason: String) = "Export failed: $reason Nothing was saved."

    fun toolFailed(step: String, lastLine: String?) =
        if (lastLine.isNullOrBlank()) "ffmpeg stopped while $step." else "ffmpeg stopped while $step ($lastLine)."

    private fun matchCount(n: Int) = if (n == 1) "1 match" else "$n matches"
}
