package de.fgchamburg.vodhelper.core.download

import de.fgchamburg.vodhelper.core.project.AudioSettings
import de.fgchamburg.vodhelper.core.project.MediaInfo
import de.fgchamburg.vodhelper.core.project.VideoSettings
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** ffprobe calls that read a downloaded video's length, settings and keyframes, and their parsers. */
object MediaProbe {
    fun infoCommand(ffprobe: String, file: String): List<String> = listOf(
        ffprobe, "-v", "error",
        "-show_entries", "format=duration:stream=index,codec_type,codec_name,width,height,r_frame_rate,pix_fmt,sample_rate,channels",
        "-of", "json", file,
    )

    /** Reads packets only (no decoding), so it is fast on a multi-hour file. */
    fun keyframesCommand(ffprobe: String, file: String): List<String> = listOf(
        ffprobe, "-v", "error", "-select_streams", "v:0",
        "-show_entries", "packet=pts_time,flags", "-of", "csv=p=0", file,
    )

    /** Null when there's no JSON object or no readable duration. Text outside the outermost {…} is ignored. */
    fun parseInfo(output: String): MediaInfo? {
        val start = output.indexOf('{')
        val end = output.lastIndexOf('}')
        if (start < 0 || end < start) return null
        val root = try {
            Json.parseToJsonElement(output.substring(start, end + 1)) as? JsonObject
        } catch (e: SerializationException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        } ?: return null
        val duration = (root["format"] as? JsonObject)?.string("duration")?.let { micros(it) } ?: return null
        val streams = (root["streams"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        return MediaInfo(
            durationMillis = duration / 1000,
            video = streams.firstOrNull { it.string("codec_type") == "video" }?.let(::video),
            audio = streams.firstOrNull { it.string("codec_type") == "audio" }?.let(::audio),
        )
    }

    private fun video(stream: JsonObject): VideoSettings? = VideoSettings(
        codec = stream.string("codec_name") ?: return null,
        width = stream.int("width") ?: return null,
        height = stream.int("height") ?: return null,
        frameRate = stream.string("r_frame_rate") ?: return null,
        pixelFormat = stream.string("pix_fmt") ?: return null,
    )

    private fun audio(stream: JsonObject): AudioSettings? = AudioSettings(
        codec = stream.string("codec_name") ?: return null,
        sampleRate = stream.int("sample_rate") ?: return null,
        channels = stream.int("channels") ?: return null,
    )

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.content

    /** ffprobe gives some numbers as strings ("48000"), others as numbers. */
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.let { it.intOrNull ?: it.content.toIntOrNull() }

    /** "1.000000,K__" → 1_000_000; null for non-key packets and unreadable times ("N/A"). */
    fun keyframeMicros(line: String): Long? {
        val parts = line.trim().split(',')
        if (parts.size < 2 || !parts[1].startsWith('K')) return null
        return micros(parts[0])
    }

    private val decimal = Regex("""(-?)(\d+)(?:\.(\d+))?""")

    /** "3.000000" → 3_000_000, "12.5" → 12_500_000, "-0.021333" → -21_333; null if not a plain decimal. More than 6 decimals are cut. */
    fun micros(decimal: String): Long? {
        val match = this.decimal.matchEntire(decimal.trim()) ?: return null
        val (sign, whole, fraction) = match.destructured
        val wholePart = whole.toLongOrNull() ?: return null
        val fractionPart = fraction.take(6).padEnd(6, '0').toLong()
        val value = wholePart * 1_000_000 + fractionPart
        return if (sign == "-") -value else value
    }
}
