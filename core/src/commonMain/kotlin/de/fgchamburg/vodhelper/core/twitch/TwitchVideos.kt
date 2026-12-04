package de.fgchamburg.vodhelper.core.twitch

import de.fgchamburg.vodhelper.core.accounts.AccountStatus
import de.fgchamburg.vodhelper.core.http.HttpClient
import de.fgchamburg.vodhelper.core.http.HttpRequest
import de.fgchamburg.vodhelper.core.http.HttpResponse
import de.fgchamburg.vodhelper.core.http.NetworkException
import de.fgchamburg.vodhelper.core.http.formEncode
import de.fgchamburg.vodhelper.core.project.Vod
import de.fgchamburg.vodhelper.core.vods.VodExpiry

sealed interface VideoListResult {
    /** Newest first. */
    data class Listed(val vods: List<Vod>) : VideoListResult
    data object NotConnected : VideoListResult
    data object AccessLost : VideoListResult
    data object Offline : VideoListResult
    data class Failed(val reason: String) : VideoListResult
}

/** The channel's past broadcasts. */
fun interface ChannelVideos {
    suspend fun pastBroadcasts(): VideoListResult
}

/** Lists the signed-in channel's past broadcasts with Helix `GET /videos`. */
class TwitchVideos(private val account: TwitchAccount, private val http: HttpClient) : ChannelVideos {
    companion object {
        const val VIDEOS_URL = "https://api.twitch.tv/helix/videos"
        const val PAGE_SIZE = 100

        /** Twitch keeps past broadcasts 60 days at most, so this is far more than a channel can have. */
        const val MAX_PAGES = 20
        const val THUMBNAIL_WIDTH = 320
        const val THUMBNAIL_HEIGHT = 180
    }

    override suspend fun pastBroadcasts(): VideoListResult {
        // Signed in but without a channel ID can only be fixed by signing in again.
        val channelId = account.channelId() ?: return if (account.status() == AccountStatus.NotConnected) {
            VideoListResult.NotConnected
        } else {
            VideoListResult.AccessLost
        }
        var token = when (val result = account.accessToken()) {
            is TokenResult.Token -> result.value
            else -> return result.toListResult()
        }
        val videos = mutableListOf<TwitchVideo>()
        var cursor: String? = null
        var pages = 0
        do {
            val url = pageUrl(channelId, cursor)
            var response = get(url, token) ?: return VideoListResult.Offline
            if (response.status == 401) {
                token = when (val result = account.forceRefresh()) {
                    is TokenResult.Token -> result.value
                    else -> return result.toListResult()
                }
                response = get(url, token) ?: return VideoListResult.Offline
                if (response.status == 401) return VideoListResult.AccessLost
            }
            if (!response.isSuccess) return VideoListResult.Failed(httpFailure(response))
            val parsed = parse(response.body) ?: return VideoListResult.Failed("unexpected answer from Twitch")
            videos += parsed.data
            cursor = parsed.pagination.cursor?.takeIf { it.isNotEmpty() }
            pages++
        } while (cursor != null && pages < MAX_PAGES)
        val vods = videos.distinctBy { it.id }.map { it.toVod() }
            .sortedWith(compareByDescending<Vod> { VodExpiry.startEpochSeconds(it.broadcastStart) ?: Long.MIN_VALUE }.thenBy { it.id })
        return VideoListResult.Listed(vods)
    }

    private fun pageUrl(channelId: String, cursor: String?): String {
        val query = listOf("user_id" to channelId, "type" to "archive", "first" to PAGE_SIZE.toString()) +
            listOfNotNull(cursor?.let { "after" to it })
        return "$VIDEOS_URL?${formEncode(query)}"
    }

    private suspend fun get(url: String, token: String): HttpResponse? = try {
        http.send(HttpRequest.get(url, listOf("Authorization" to "Bearer $token", "Client-Id" to account.auth.clientIdValue)))
    } catch (e: NetworkException) {
        null
    }

    private fun parse(body: String): VideosResponse? = try {
        twitchJson.decodeFromString<VideosResponse>(body)
    } catch (e: kotlinx.serialization.SerializationException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    private fun httpFailure(response: HttpResponse): String {
        val message = try {
            twitchJson.decodeFromString<TwitchError>(response.body).message
        } catch (e: Exception) {
            ""
        }
        return "Twitch answered HTTP ${response.status}" + if (message.isNotBlank()) ": $message" else ""
    }

    private fun TokenResult.toListResult(): VideoListResult = when (this) {
        is TokenResult.Token -> error("not an error")
        TokenResult.NotConnected -> VideoListResult.NotConnected
        TokenResult.AccessLost -> VideoListResult.AccessLost
        TokenResult.Offline -> VideoListResult.Offline
    }

    private fun TwitchVideo.toVod() = Vod(
        id = id,
        title = title,
        broadcastStart = createdAt,
        lengthMillis = parseTwitchDuration(duration),
        thumbnailUrl = thumbnailUrl
            .replace("%{width}", THUMBNAIL_WIDTH.toString())
            .replace("%{height}", THUMBNAIL_HEIGHT.toString()),
    )
}

private val DURATION = Regex("""^(?:(\d+)h)?(?:(\d+)m)?(?:(\d+)s)?$""")

/** Twitch's "3h8m33s" in milliseconds; 0 when it can't be read. */
internal fun parseTwitchDuration(text: String): Long {
    val match = DURATION.matchEntire(text) ?: return 0
    val (h, m, s) = match.destructured
    return ((h.toLongOrNull() ?: 0) * 3600 + (m.toLongOrNull() ?: 0) * 60 + (s.toLongOrNull() ?: 0)) * 1000
}
