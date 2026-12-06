package de.fgchamburg.vodhelper.core.marking

import de.fgchamburg.vodhelper.core.player.PlayerMessages

/** Plain-language texts for marking matches in the editor, shown to the user. */
object MarkMessages {
    const val MATCHES = "Matches"
    const val MATCH_START = "Match start"
    const val MATCH_END = "Match end"
    const val UNDO = "Undo"
    const val DELETE = "Delete"
    const val KEYS = "Keys: I match start · O match end · Ctrl / Cmd + Z undo"
    const val EMPTY_LIST = "No matches yet. Go to where a match begins and press Match start, then Match end where it finishes."

    const val PREPARING = "Finding where each VOD can be cut… the first time this can take a few minutes."
    const val START_AT_END = "This is the very end of the last VOD, so no match can start here."
    const val NO_START = "Set the match start first, then the match end."
    const val END_BEFORE_START = "The match end has to come after its start. Go past the start, or set a new start."
    const val ACROSS_VODS =
        "A match can't run across two VODs: the stream restarted there, and cutting across it would need re-encoding. " +
            "Mark it as two matches instead."
    const val EDGE_AT_VOD = "A match can't run across two VODs, so this edge stops where its VOD ends."
    const val EDGE_AT_OTHER_EDGE = "A match's start has to stay before its end."

    fun insideMatch(number: Int) =
        "This spot is already inside match $number. Go outside it, or drag match $number's edges on the time bar."

    fun overlaps(number: Int) = "Matches can't overlap: this one would cover part of match $number."

    fun edgeAtMatch(number: Int) = "Matches can't overlap, so this edge stops at match $number."

    /** Shown while a start is set and its end isn't yet. */
    fun pendingStart(globalMillis: Long) =
        "Start set at ${PlayerMessages.time(globalMillis)}. Now go to where the match ends and press Match end."

    fun cutPointsUnreadable(vodIndex: Int) =
        "Can't find where ${PlayerMessages.vodLabel(vodIndex)} can be cut. Download it again, or check the video tools in Settings."

    /** "Match 2 · VOD 1". */
    fun title(block: MatchBlock) = "Match ${block.number} · ${PlayerMessages.vodLabel(block.vodIndex)}"

    /** "0:12:34.000 – 0:20:00.000", on the time bar's clock. */
    fun span(block: MatchBlock) = PlayerMessages.time(block.startMillis) + " – " + PlayerMessages.time(block.endMillis)

    /** "Length 0:07:26.000". */
    fun length(block: MatchBlock) = "Length " + PlayerMessages.time(block.lengthMillis)
}
