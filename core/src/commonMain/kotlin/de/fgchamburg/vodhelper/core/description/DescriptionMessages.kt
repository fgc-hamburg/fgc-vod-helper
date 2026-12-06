package de.fgchamburg.vodhelper.core.description

/** Plain-language texts for the YouTube description, shown to the user. */
object DescriptionMessages {
    const val SECTION = "YouTube description"
    const val HEADER_LABEL = "Header"
    const val HEADER_HINT = "Text above the chapters, e.g. the event name and a link to the results"
    const val PREVIEW_LABEL = "Preview"
    const val COPY = "Copy description"
    const val COPIED = "Copied"
    const val CHAPTERS_HINT =
        "One chapter per match, with its start in the exported video. Fill in match details in the editor to name them."

    fun tooFewMatches(count: Int): String =
        "YouTube shows chapters only when there are at least ${DescriptionBuilder.MIN_CHAPTERS} matches. " +
            if (count == 1) "There is 1 so far." else "There are $count so far."

    fun tooShort(number: Int, lengthMillis: Long): String =
        "Match $number is only ${lengthMillis / 1000} s long. " +
            "YouTube shows chapters only when each one is at least 10 seconds, so lengthen or remove it."
}
