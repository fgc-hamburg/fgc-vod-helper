package de.fgchamburg.vodhelper.core.youtube

import de.fgchamburg.vodhelper.core.project.Visibility

/** Texts the app shows around uploading to YouTube. */
object UploadMessages {
    const val UPLOAD = "Upload to YouTube"
    const val VISIBILITY_LABEL = "Who can watch it on YouTube"
    const val PRIVATE_NOTE =
        "Until Google has reviewed this app, YouTube makes every uploaded video private, whatever you pick here."
    const val CHOOSE_FOLDER_TITLE = "Choose where to keep the video"
    const val NOT_AVAILABLE = "Uploading to YouTube isn't available in this build of the app."
    const val CONNECT_FIRST = "Connect YouTube first, then click Upload to YouTube again."
    const val STARTING = "Starting the upload…"
    const val PAUSE = "Pause upload"
    const val RESUME = "Resume upload"
    const val DISCARD = "Discard upload"
    const val PAUSED = "Upload paused. Resume it to continue where it stopped."
    const val OPEN_STUDIO = "Open in YouTube Studio"
    const val QUOTA_EXCEEDED =
        "YouTube's daily upload limit for this app is used up (about 6 uploads a day). " +
            "Resume the upload tomorrow; the video stays saved on this computer."
    const val UPLOAD_LIMIT = "YouTube won't take more uploads from this channel right now. Resume the upload later."
    const val CONNECTION_LOST =
        "Lost the connection to YouTube. Check your internet connection, then resume the upload."
    const val ACCESS_LOST = "YouTube access was lost. Reconnect YouTube, then resume the upload."
    const val VIDEO_MISSING = "The exported video isn't in its folder any more. Discard this upload and upload again."
    const val TITLE_EMPTY = "Type a video title before uploading."
    const val TITLE_ANGLE_BRACKETS = "YouTube doesn't allow < or > in the title."
    const val DESCRIPTION_ANGLE_BRACKETS = "YouTube doesn't allow < or > in the description."

    private const val MB = 1024L * 1024
    private const val GB = 1024L * MB

    fun titleTooLong(chars: Int) = "YouTube allows titles of up to 100 characters. This one has $chars."

    fun descriptionTooLong(bytes: Int) =
        "The description is too long for YouTube (it allows 5000 bytes; this one has $bytes)."

    fun visibility(v: Visibility) = when (v) {
        Visibility.PRIVATE -> "Private"
        Visibility.UNLISTED -> "Unlisted"
        Visibility.PUBLIC -> "Public"
    }

    /** Sizes in GB with one decimal, or in whole MB under 1 GB; everything rounded down, the same in every locale. */
    fun uploading(p: UploadProgress): String {
        val total = p.totalBytes.coerceAtLeast(0)
        val sent = p.sentBytes.coerceIn(0, total)
        val sizes = if (total >= GB) "${gigabytes(sent)} of ${gigabytes(total)} GB" else "${sent / MB} of ${total / MB} MB"
        val percent = if (total == 0L) 0 else sent * 100 / total
        return "Uploading to YouTube… $sizes ($percent %)"
    }

    fun done(title: String, v: Visibility) =
        "Uploaded \u201c$title\u201d to YouTube as a ${visibility(v).lowercase()} video."

    fun notFinished(title: String) =
        "The upload of \u201c$title\u201d isn't finished. Resume it to continue where it stopped."

    fun refused(reason: String) = "YouTube refused the upload: $reason"

    private fun gigabytes(bytes: Long): String {
        val tenths = bytes * 10 / GB
        return "${tenths / 10}.${tenths % 10}"
    }
}
