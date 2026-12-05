package de.fgchamburg.vodhelper.core.vods

import de.fgchamburg.vodhelper.core.project.DownloadState
import de.fgchamburg.vodhelper.core.project.Vod
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Turns VODs into [VodRow]s, with dates in [zone]. Display only; nothing here feeds an export. */
class VodLabels(private val zone: ZoneId) {
    // English like the rest of the app, whatever the computer's language.
    private val format = DateTimeFormatter.ofPattern("EEE d MMM yyyy, HH:mm", Locale.ENGLISH)

    /** "Sat 14 Nov 2026, 14:00" in [zone]; the text as given when it can't be read. */
    fun date(iso: String): String =
        VodExpiry.startEpochSeconds(iso)?.let { format.format(Instant.ofEpochSecond(it).atZone(zone)) } ?: iso

    fun row(vod: Vod, retentionDays: Int, nowEpochSeconds: Long, onTwitch: Boolean = true): VodRow {
        // Once downloaded, Twitch deleting the VOD no longer matters.
        val days = if (vod.download == DownloadState.DONE) null
        else VodExpiry.daysLeft(vod.broadcastStart, retentionDays, nowEpochSeconds)
        return VodRow(
            id = vod.id,
            title = VodMessages.title(vod.title),
            date = date(vod.broadcastStart),
            length = VodMessages.length(vod.lengthMillis),
            thumbnailUrl = vod.thumbnailUrl,
            expiry = VodMessages.daysLeft(days),
            expiresSoon = days != null && days <= VodMessages.SOON_DAYS,
            note = if (onTwitch) null else VodMessages.NOT_ON_TWITCH,
        )
    }
}
