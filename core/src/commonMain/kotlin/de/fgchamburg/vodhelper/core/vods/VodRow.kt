package de.fgchamburg.vodhelper.core.vods

/** One VOD, ready to show. [expiry] is null when unknown; [note] e.g. "No longer on Twitch". */
data class VodRow(
    val id: String,
    val title: String,
    val date: String,
    val length: String,
    val thumbnailUrl: String,
    val expiry: String?,
    val expiresSoon: Boolean,
    val note: String? = null,
)
