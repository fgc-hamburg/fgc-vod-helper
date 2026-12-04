package de.fgchamburg.vodhelper.core.vods

/** Plain-language texts about picking VODs, shown to the user. */
object VodMessages {
    const val SECTION = "VODs"
    const val NONE_PICKED = "No VODs picked yet. Pick the past broadcasts that belong to this event."
    const val PICK = "Pick VODs"
    const val CHANGE = "Change VODs"
    const val PICKER_TITLE = "Pick the VODs from this event"
    const val PICKER_HINT =
        "Tick every past broadcast that belongs to this event, then save. The project keeps them in the order they were broadcast."
    const val LOADING = "Loading past broadcasts from Twitch…"
    const val EMPTY =
        "Twitch has no past broadcasts for this channel. Check that \"Store past broadcasts\" is on in the channel's Twitch settings."
    const val NOT_CONFIGURED = "This version of the app can't connect to Twitch."
    const val NOT_CONNECTED = "Twitch isn't connected. Connect it in Settings, then try again."
    const val ACCESS_LOST = "The app lost access to Twitch. Reconnect it in Settings, then try again."
    const val OFFLINE = "Couldn't reach Twitch. Check your internet connection and try again."
    const val TRY_AGAIN = "Try again"
    const val CANCEL = "Cancel"
    const val NOT_ON_TWITCH = "No longer on Twitch"
    const val UNTITLED = "Untitled broadcast"
    const val REMOVE_TITLE = "Remove VODs with match marks?"
    const val REMOVE_EXPLAIN = "Removing a VOD also deletes the match marks on it. This can't be undone."
    const val REMOVE_CONFIRM = "Remove and delete marks"
    const val REMOVE_KEEP = "Keep them"
    const val RETENTION_HEADING = "How long Twitch keeps past broadcasts"
    const val RETENTION_HINT =
        "Used to estimate how many days are left to download each VOD. Twitch doesn't tell the app, so pick what fits the channel."

    /** Days left at or below this are shown as a warning. */
    const val SOON_DAYS = 2

    fun failed(reason: String) = "Couldn't load the past broadcasts: $reason"

    fun save(count: Int) = "Save selection (" + plural(count, "VOD") + ")"

    fun removeLine(removal: VodMarks) =
        "\"${title(removal.vod.title)}\" has " + plural(removal.marks, "match mark") + "."

    fun title(title: String) = title.ifBlank { UNTITLED }

    /** Null when the expiry isn't known. */
    fun daysLeft(days: Int?): String? = when {
        days == null -> null
        days < 0 -> "Twitch has probably deleted it already"
        days == 0 -> "Less than a day left on Twitch"
        else -> "About " + plural(days, "day") + " left on Twitch"
    }

    fun retentionChoice(days: Int) = when (days) {
        7 -> "7 days (most channels)"
        14 -> "14 days (Twitch Affiliates)"
        60 -> "60 days (Twitch Partners, or with Turbo or Prime)"
        else -> "$days days"
    }

    /** "45:10", or "2:05:03" from an hour on. */
    fun length(millis: Long): String {
        val total = millis / 1000
        val h = total / 3600
        val m = total % 3600 / 60
        val s = total % 60
        return if (h > 0) "$h:${two(m)}:${two(s)}" else "$m:${two(s)}"
    }

    private fun two(n: Long) = n.toString().padStart(2, '0')

    private fun plural(n: Int, word: String) = if (n == 1) "1 $word" else "$n ${word}s"
}
