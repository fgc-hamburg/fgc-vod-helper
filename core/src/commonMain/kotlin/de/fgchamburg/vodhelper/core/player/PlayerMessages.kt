package de.fgchamburg.vodhelper.core.player

/** Plain-language texts for the editor's video player, shown to the user. */
object PlayerMessages {
    const val OPEN_EDITOR = "Open editor"
    const val NOT_ALL_DOWNLOADED = "The editor opens once every VOD is downloaded."
    const val TOOLS_CHECKING = "Checking the video tools… try again in a moment."
    const val BACK = "Back to project"
    const val PLAY = "Play"
    const val PAUSE = "Pause"
    const val BACK_30 = "−30 s"
    const val BACK_5 = "−5 s"
    const val FORWARD_5 = "+5 s"
    const val FORWARD_30 = "+30 s"
    const val PREVIOUS_FRAME = "◀ Frame"
    const val NEXT_FRAME = "Frame ▶"
    const val KEYS = "Keys: Space play or pause · ← / → 5 s · Shift + ← / → 30 s · , / . one frame"

    /** Always "h:mm:ss.mmm", e.g. "0:12:34.567", so frame steps show; negative times show as 0. */
    fun time(millis: Long): String {
        val ms = millis.coerceAtLeast(0)
        val h = ms / 3_600_000
        val m = ms % 3_600_000 / 60_000
        val s = ms % 60_000 / 1000
        return "$h:${pad(m, 2)}:${pad(s, 2)}.${pad(ms % 1000, 3)}"
    }

    /** "0:12:34.567 / 4:10:00.000". */
    fun overall(positionMillis: Long, totalMillis: Long) = time(positionMillis) + " / " + time(totalMillis)

    /** "VOD 2, 0:12:34.567". */
    fun vodTime(point: TimelinePoint) = vodLabel(point.vodIndex) + ", " + time(point.offsetMillis)

    /** "VOD 1" for [index] 0. */
    fun vodLabel(index: Int) = "VOD ${index + 1}"

    fun unavailable(reason: String) = "The video player can't start: $reason"

    private fun pad(n: Long, digits: Int) = n.toString().padStart(digits, '0')
}
