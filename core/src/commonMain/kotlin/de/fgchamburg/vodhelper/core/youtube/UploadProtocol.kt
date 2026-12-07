package de.fgchamburg.vodhelper.core.youtube

import de.fgchamburg.vodhelper.core.project.Visibility
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable

/** The pieces of YouTube's resumable upload (`videos.insert`) that need no network: addresses, JSON, ranges, checks. */
object UploadProtocol {
    const val START_URL = "https://www.googleapis.com/upload/youtube/v3/videos?uploadType=resumable&part=snippet,status"

    /** A multiple of 256 KiB, as YouTube requires for every chunk but the last. */
    const val CHUNK_BYTES = 8 * 1024 * 1024
    const val MAX_TITLE_CHARS = 100
    const val MAX_DESCRIPTION_BYTES = 5000

    private val RANGE = Regex("""bytes=(\d+)-(\d+)""")

    fun metadataJson(title: String, description: String, visibility: Visibility): String =
        youtubeJson.encodeToString(VideoMetadata.serializer(), VideoMetadata(Snippet(title, description), Status(visibility)))

    fun contentRange(first: Long, lastInclusive: Long, total: Long) = "bytes $first-$lastInclusive/$total"

    fun statusRange(total: Long) = "bytes */$total"

    /** How many bytes YouTube has, from its `Range` answer (`bytes=0-999` → 1000); 0 when it has none. */
    fun receivedBytes(range: String?): Long {
        val match = range?.let { RANGE.matchEntire(it.trim()) } ?: return 0
        return match.groupValues[2].toLongOrNull()?.plus(1) ?: 0
    }

    fun videoId(body: String): String? = parse(body, UploadedVideo.serializer())?.id

    fun errorReason(body: String): String? = parse(body, ErrorResponse.serializer())?.error?.errors?.firstOrNull()?.reason

    fun errorMessage(body: String): String? = parse(body, ErrorResponse.serializer())?.error?.message

    fun studioUrl(videoId: String) = "https://studio.youtube.com/video/$videoId/edit"

    /** What YouTube would refuse in the title or description, in plain words; null when both are fine. */
    fun metadataProblem(title: String, description: String): String? {
        val trimmed = title.trim()
        val titleChars = trimmed.count { !it.isLowSurrogate() }
        val descriptionBytes = description.encodeToByteArray().size
        return when {
            trimmed.isEmpty() -> UploadMessages.TITLE_EMPTY
            titleChars > MAX_TITLE_CHARS -> UploadMessages.titleTooLong(titleChars)
            hasAngleBrackets(title) -> UploadMessages.TITLE_ANGLE_BRACKETS
            descriptionBytes > MAX_DESCRIPTION_BYTES -> UploadMessages.descriptionTooLong(descriptionBytes)
            hasAngleBrackets(description) -> UploadMessages.DESCRIPTION_ANGLE_BRACKETS
            else -> null
        }
    }

    private fun hasAngleBrackets(text: String) = '<' in text || '>' in text

    private fun <T> parse(body: String, serializer: kotlinx.serialization.KSerializer<T>): T? =
        try {
            youtubeJson.decodeFromString(serializer, body)
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

    @Serializable
    private class VideoMetadata(val snippet: Snippet, val status: Status)

    @Serializable
    private class Snippet(val title: String, val description: String)

    @Serializable
    private class Status(val privacyStatus: Visibility)

    @Serializable
    private class UploadedVideo(val id: String? = null)

    @Serializable
    private class ErrorResponse(val error: ErrorBody? = null)

    @Serializable
    private class ErrorBody(val message: String? = null, val errors: List<ErrorItem> = emptyList())

    @Serializable
    private class ErrorItem(val reason: String? = null)
}
