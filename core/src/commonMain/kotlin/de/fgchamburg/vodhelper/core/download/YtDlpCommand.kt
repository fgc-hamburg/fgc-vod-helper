package de.fgchamburg.vodhelper.core.download

/** The yt-dlp command that downloads one Twitch VOD. */
object YtDlpCommand {
    fun url(vodId: String) = "https://www.twitch.tv/videos/$vodId"

    fun fileName(vodId: String) = "$vodId.mp4"

    /** [vodsDir]: the project's `vods` folder. [ffmpegDir]: folder holding the bundled ffmpeg and ffprobe. */
    fun download(ytDlp: String, ffmpegDir: String, vodsDir: String, vodId: String): List<String> = listOf(
        ytDlp,
        "--ignore-config",
        "--no-playlist",
        "--newline",
        "--progress-template", YtDlpProgress.TEMPLATE,
        "-f", "best",
        // Keeps partial files and continues them; never pass --no-part or --no-continue.
        "--continue",
        // yt-dlp skips fragments it can't fetch by default, leaving holes in the video. Fail and resume instead.
        "--abort-on-unavailable-fragments",
        "--fragment-retries", "10",
        "--retry-sleep", "fragment:exp=1:20",
        // yt-dlp rewrites Twitch's MPEG-TS stream into a real MP4 with the bundled ffmpeg.
        "--ffmpeg-location", ffmpegDir,
        // The folder goes through -P, not the output template, so a "%" in its name can't break it.
        "-P", vodsDir,
        "-o", fileName(vodId),
        url(vodId),
    )
}
