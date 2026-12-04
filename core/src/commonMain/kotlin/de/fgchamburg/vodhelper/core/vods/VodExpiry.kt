package de.fgchamburg.vodhelper.core.vods

import kotlin.time.Instant

/** Twitch doesn't say when it deletes a past broadcast, so it is estimated from its start and the channel's retention. */
object VodExpiry {
    /** Most channels; Affiliates get 14, Partners and Turbo / Prime users 60 (Twitch help, "On-Demand Content"). */
    const val DEFAULT_RETENTION_DAYS = 7
    val RETENTION_CHOICES = listOf(7, 14, 60)
    private const val DAY_SECONDS = 86_400L

    /** An ISO-8601 time as Twitch gives it, in epoch seconds; null when it can't be read. */
    fun startEpochSeconds(iso: String): Long? = try {
        Instant.parse(iso).epochSeconds
    } catch (e: IllegalArgumentException) {
        null
    }

    /** Whole days left before Twitch deletes the VOD, rounded down; negative once past. Null when unknown. */
    fun daysLeft(broadcastStart: String, retentionDays: Int, nowEpochSeconds: Long): Int? {
        val start = startEpochSeconds(broadcastStart) ?: return null
        val secondsLeft = start + retentionDays * DAY_SECONDS - nowEpochSeconds
        return Math.floorDiv(secondsLeft, DAY_SECONDS).toInt()
    }
}
