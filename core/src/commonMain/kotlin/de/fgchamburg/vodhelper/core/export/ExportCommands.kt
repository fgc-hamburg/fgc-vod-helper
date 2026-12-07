package de.fgchamburg.vodhelper.core.export

import de.fgchamburg.vodhelper.core.download.MediaProbe
import de.fgchamburg.vodhelper.core.player.FrameRate
import de.fgchamburg.vodhelper.core.project.AudioSettings
import de.fgchamburg.vodhelper.core.project.VideoSettings
import kotlin.math.abs

/**
 * The ffmpeg and ffprobe calls of an export. Every flag is fixed, so the same project, files and tools give the
 * same bytes. Video pieces are copied (or re-encoded with fixed settings), audio pieces are decoded to FLAC and
 * the join encodes the audio once; see the FGC-16 plan for why.
 */
object ExportCommands {
    /** Half a millisecond: past a keyframe (whose time ffprobe rounds to the µs), never past the next frame. */
    const val NUDGE_MICROS = 500L
    const val AUDIO_BITRATE = "256k"
    const val VIDEO_BITRATE = "6M"

    /** No metadata, chapters or encoder strings that differ between runs. */
    val FIXED_FLAGS = listOf(
        "-map_metadata", "-1", "-map_chapters", "-1",
        "-fflags", "+bitexact", "-flags:v", "+bitexact", "-flags:a", "+bitexact",
    )

    private fun start(ffmpeg: String) = listOf(ffmpeg, "-v", "error", "-nostdin", "-y", "-progress", "pipe:1", "-nostats")

    /** 2_021_333 → "2.021333"; locale-free. */
    fun seconds(micros: Long): String {
        val sign = if (micros < 0) "-" else ""
        val m = abs(micros)
        return "$sign${m / 1_000_000}.${(m % 1_000_000).toString().padStart(6, '0')}"
    }

    private fun seek(micros: Long) = listOf("-seek_timestamp", "1", "-ss", seconds(micros))

    /**
     * Copies the video from the keyframe at [startMicros]. [limitMicros] (from [copyLimitMicros]) stops before the
     * end keyframe; null copies to the file's end.
     */
    fun videoCopy(ffmpeg: String, input: String, startMicros: Long, limitMicros: Long?, output: String): List<String> {
        val ss = startMicros + NUDGE_MICROS
        return start(ffmpeg) + seek(ss) + limitMicros.duration(ss) + listOf("-i", input, "-map", "0:v:0", "-c", "copy") +
            FIXED_FLAGS + listOf("-f", "mpegts", output)
    }

    /** Re-encodes the video from [startMicros] to just before [endMicros] (null: to the end) into [target]. */
    fun videoReencode(ffmpeg: String, input: String, startMicros: Long, endMicros: Long?, target: VideoSettings, output: String): List<String> {
        val ss = (startMicros - NUDGE_MICROS).coerceAtLeast(0)
        val rate = FrameRate.parse(target.frameRate) ?: FrameRate.DEFAULT
        val gop = ((2 * rate.num + rate.den / 2) / rate.den).coerceAtLeast(1)
        return start(ffmpeg) + seek(ss) + endMicros?.let { it - NUDGE_MICROS }.duration(ss) + listOf(
            "-i", input, "-map", "0:v:0",
            "-vf", "scale=${target.width}:${target.height},fps=${target.frameRate},format=${target.pixelFormat}",
            "-c:v", "libopenh264", "-threads", "1", "-b:v", VIDEO_BITRATE, "-g", "$gop",
        ) + FIXED_FLAGS + listOf("-f", "mpegts", output)
    }

    /** Decodes the audio from [startMicros] to [endMicros] (null: to the end), sample-exact, into FLAC at [target]'s rate and channels. */
    fun audio(ffmpeg: String, input: String, startMicros: Long, endMicros: Long?, target: AudioSettings, output: String): List<String> =
        start(ffmpeg) + seek(startMicros) + endMicros.duration(startMicros) + listOf(
            "-i", input, "-map", "0:a:0", "-c:a", "flac", "-ar", "${target.sampleRate}", "-ac", "${target.channels}",
        ) + FIXED_FLAGS + listOf("-f", "flac", output)

    private fun Long?.duration(from: Long) = this?.let { listOf("-t", seconds(it - from)) }.orEmpty()

    /** The video packets around [endMicros], in decode order, for [copyLimitMicros]. */
    fun endPackets(ffprobe: String, input: String, endMicros: Long): List<String> = listOf(
        ffprobe, "-v", "error", "-select_streams", "v:0",
        "-read_intervals", "${seconds((endMicros - 3_000_000).coerceAtLeast(0))}%${seconds(endMicros + 1_000_000)}",
        "-show_entries", "packet=pts_time,dts_time", "-of", "csv=p=0", input,
    )

    /**
     * Where a copy stops so it ends right before the end keyframe: stream copy cuts by decode time, so this is
     * halfway between the decode times of the packet before the end keyframe and the keyframe itself.
     * [lines] are [endPackets]' output; null when the end keyframe isn't among them.
     */
    fun copyLimitMicros(lines: List<String>, endMicros: Long): Long? {
        val packets = lines.mapNotNull { line ->
            val parts = line.trim().split(',')
            if (parts.size < 2) return@mapNotNull null
            val pts = MediaProbe.micros(parts[0]) ?: return@mapNotNull null
            val dts = MediaProbe.micros(parts[1]) ?: return@mapNotNull null
            pts to dts
        }
        val i = packets.indexOfFirst { it.first == endMicros }
        if (i <= 0) return null
        return (packets[i - 1].second + packets[i].second).floorDiv(2)
    }

    /** The video length of a written piece, for a piece cut to the end of its VOD: its sound is cut to the same length. */
    fun pieceLength(ffprobe: String, piece: String): List<String> = listOf(
        ffprobe, "-v", "error", "-select_streams", "v:0", "-show_entries", "stream=duration", "-of", "csv=p=0", piece,
    )

    /** A concat demuxer list of [files] (names relative to the list's folder), in order. */
    fun concatList(files: List<String>): String =
        "ffconcat version 1.0\n" + files.joinToString("") { "file '${it.replace("'", "'\\''")}'\n" }

    /** Joins the video and audio pieces into one MP4, encoding the audio once. */
    fun join(ffmpeg: String, videoList: String, audioList: String, target: AudioSettings, output: String): List<String> =
        start(ffmpeg) + listOf(
            "-f", "concat", "-safe", "0", "-i", videoList,
            "-f", "concat", "-safe", "0", "-i", audioList,
            "-map", "0:v:0", "-map", "1:a:0",
            "-c:v", "copy", "-c:a", "aac", "-b:a", AUDIO_BITRATE, "-ar", "${target.sampleRate}", "-ac", "${target.channels}", "-threads", "1",
        ) + FIXED_FLAGS + listOf("-movflags", "+faststart", "-f", "mp4", output)

    /** "out_time_us=1234567" → 1_234_567; null for other lines and "N/A". */
    fun progressMicros(line: String): Long? =
        line.trim().takeIf { it.startsWith("out_time_us=") }?.substringAfter('=')?.toLongOrNull()?.coerceAtLeast(0)

    /** Each piece may end a few ms off its cut (audio frames, the container), so a little slack per match. */
    fun lengthMatches(actualMillis: Long, expectedMillis: Long, matches: Int): Boolean =
        abs(actualMillis - expectedMillis) <= 250 + 5L * matches
}
