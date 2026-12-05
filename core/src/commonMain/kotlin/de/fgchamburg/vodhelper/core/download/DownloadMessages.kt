package de.fgchamburg.vodhelper.core.download

import de.fgchamburg.vodhelper.core.project.MediaInfo
import de.fgchamburg.vodhelper.core.project.VideoSettings
import de.fgchamburg.vodhelper.core.vods.VodMessages

/** Plain-language texts about downloading VODs, shown to the user. Numbers use integer math, no locale. */
object DownloadMessages {
    const val DOWNLOAD = "Download"
    const val DOWNLOAD_ALL = "Download all"
    const val PAUSE = "Pause"
    const val RESUME = "Resume"
    const val TRY_AGAIN = "Try again"
    const val CANCEL = "Cancel download"

    const val NOT_DOWNLOADED = "Not downloaded yet"
    const val WAITING = "Waiting for the other downloads to finish"
    const val STARTING = "Starting the download…"
    const val CHECKING = "Checking the downloaded video…"
    const val PAUSED = "Paused. Resume continues where it stopped."
    const val INTERRUPTED = "The last download didn't finish. Try again continues where it stopped."
    const val EXPIRED = "Twitch no longer has this VOD: it has expired or was deleted, so it can't be downloaded."
    const val SUBSCRIBERS_ONLY =
        "Twitch only lets subscribers watch this VOD, so the app can't download it. " +
            "Make the channel's past broadcasts visible to everyone on Twitch, then try again."
    const val RETRYING = "The connection to Twitch was lost. Trying again in 30 seconds…"
    const val CONNECTION_LOST =
        "The connection to Twitch was lost. Check your internet connection, then click Try again. " +
            "The download continues where it stopped."
    const val UPDATING_YT_DLP = "yt-dlp is being updated. Try again in a moment."
    const val CLOSE_HINT = "Downloads pause while the project is closed and continue when you open it again."
    const val TOOLS_CHECKING = "The app is still checking its video tools. Try again in a moment."

    const val DISK_TITLE = "Not enough free disk space"
    const val DISK_ANYWAY = "Download anyway"
    const val DISK_CANCEL = "Cancel"

    private const val MB = 1_000_000L
    private const val GB = 1_000_000_000L

    fun diskWarning(c: DiskCheck.NotEnough) =
        "These downloads need about ${gb(c.neededBytes)}, but only ${gb(c.freeBytes)} is free on this disk. " +
            "Free up space or download fewer VODs."

    /** Only for unexpected exceptions; yt-dlp failures use ToolMessages.downloadFailed. */
    fun failed(reason: String) = "Download failed: $reason."

    /** "812.4 MB" below 1 GB, else "2.9 GB": decimal units, one decimal, rounded down. */
    fun size(bytes: Long): String = if (bytes < GB) oneDecimal(bytes, MB) + " MB" else gb(bytes)

    fun speed(bytesPerSecond: Long) = size(bytesPerSecond) + "/s"

    fun timeLeft(seconds: Long): String = when {
        seconds < 60 -> "Less than a minute left"
        seconds < 3_600 -> "About ${seconds / 60} min left"
        else -> "About ${seconds / 3_600} h ${seconds % 3_600 / 60} min left"
    }

    /** E.g. "42% · 1.2 GB of 2.9 GB · 12.5 MB/s · About 5 min left"; leaves out what yt-dlp doesn't know. */
    fun progress(p: DownloadProgress): String {
        val total = p.totalBytes?.takeIf { it > 0 }
        val parts = buildList {
            if (total != null) {
                add("${minOf(100, p.downloadedBytes * 100 / total)}%")
                add("${size(p.downloadedBytes)} of ${size(total)}")
            } else {
                add(size(p.downloadedBytes))
            }
            p.bytesPerSecond?.let { add(speed(it)) }
            p.secondsLeft?.let { add(timeLeft(it)) }
        }
        return parts.joinToString(" · ")
    }

    /** "Downloaded · 2:32:11 · 1920×1080, 60 fps". */
    fun downloaded(media: MediaInfo?): String {
        if (media == null) return "Downloaded"
        val length = "Downloaded · " + VodMessages.length(media.durationMillis)
        val video = media.video ?: return length
        return "$length · ${picture(video)}"
    }

    private fun picture(video: VideoSettings): String {
        val size = "${video.width}×${video.height}"
        return fps(video.frameRate)?.let { "$size, $it fps" } ?: size
    }

    /** "60/1" → "60", "30000/1001" → "29.97" (rounded down); null when unreadable. */
    private fun fps(frameRate: String): String? {
        val num = frameRate.substringBefore('/').toLongOrNull() ?: return null
        val den = (if ('/' in frameRate) frameRate.substringAfter('/').toLongOrNull() else 1L) ?: return null
        if (num <= 0 || den <= 0) return null
        if (num % den == 0L) return (num / den).toString()
        val hundredths = num * 100 / den
        return "${hundredths / 100}.${(hundredths % 100).toString().padStart(2, '0')}"
    }

    private fun gb(bytes: Long) = oneDecimal(bytes, GB) + " GB"

    private fun oneDecimal(bytes: Long, unit: Long): String {
        val tenths = bytes / (unit / 10)
        return "${tenths / 10}.${tenths % 10}"
    }
}
