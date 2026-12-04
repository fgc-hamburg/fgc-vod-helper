package de.fgchamburg.vodhelper.core.twitch

import de.fgchamburg.vodhelper.core.Clock
import de.fgchamburg.vodhelper.core.accounts.AccountCredential
import de.fgchamburg.vodhelper.core.accounts.AccountKind
import de.fgchamburg.vodhelper.core.accounts.InMemorySecretStore
import de.fgchamburg.vodhelper.core.accounts.StoredAccount
import de.fgchamburg.vodhelper.core.http.FakeHttpClient
import de.fgchamburg.vodhelper.core.http.HttpRequest
import de.fgchamburg.vodhelper.core.http.HttpResponse
import de.fgchamburg.vodhelper.core.http.NetworkException
import de.fgchamburg.vodhelper.core.project.Vod
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class TwitchVideosTest {
    private val now = 1_000L
    private val store = InMemorySecretStore()
    private val stored = StoredAccount(AccountKind.TWITCH, store, true)
    private val firstPage = "https://api.twitch.tv/helix/videos?user_id=123&type=archive&first=100"

    private fun video(id: String, created: String, duration: String, thumb: String = "https://t/$id-%{width}x%{height}.jpg") =
        """{"id":"$id","user_id":"123","title":"Video $id","created_at":"$created","published_at":"$created",""" +
            """"thumbnail_url":"$thumb","duration":"$duration","type":"archive","viewable":"public"}"""

    private fun page(vararg videos: String, cursor: String? = null) = HttpResponse(
        200,
        """{"data":[${videos.joinToString(",")}],"pagination":{${cursor?.let { "\"cursor\":\"$it\"" } ?: ""}}}""",
    )

    private fun signedIn(accountId: String? = "123", needsReconnect: Boolean = false) = stored.save(
        AccountCredential(
            "FGCHamburg", "a1", refreshSecret = "r1", accountId = accountId,
            expiresAtEpochSeconds = now + 10_000, needsReconnect = needsReconnect,
        ),
    )

    private fun videos(handler: (HttpRequest) -> HttpResponse): Pair<TwitchVideos, FakeHttpClient> {
        val http = FakeHttpClient(handler)
        return TwitchVideos(TwitchAccount(stored, TwitchAuth("cid", http, Clock { now })), http) to http
    }

    private val tokenOk = HttpResponse(200, """{"access_token":"a2","expires_in":14000,"refresh_token":"r2"}""")

    @Test
    fun `asks for the channel's past broadcasts with the token and client id`() = runTest {
        signedIn()
        val (videos, http) = videos { page() }

        videos.pastBroadcasts()

        val request = http.requests.single()
        assertEquals("GET", request.method)
        assertEquals(firstPage, request.url)
        assertEquals(listOf("Authorization" to "Bearer a1", "Client-Id" to "cid"), request.headers)
    }

    @Test
    fun `maps id, title, start, length and a 320x180 thumbnail`() = runTest {
        signedIn()
        val (videos, _) = videos { page(video("2301", "2026-11-14T13:00:05Z", "3h2m1s")) }

        val listed = assertIs<VideoListResult.Listed>(videos.pastBroadcasts())

        assertEquals(
            listOf(Vod("2301", "Video 2301", "2026-11-14T13:00:05Z", 10_921_000, "https://t/2301-320x180.jpg")),
            listed.vods,
        )
    }

    @Test
    fun `reads short durations and a missing thumbnail`() = runTest {
        signedIn()
        val (videos, _) = videos {
            page(
                video("1", "2026-11-14T10:00:00Z", "45m10s", thumb = ""),
                video("2", "2026-11-14T09:00:00Z", "12s"),
                video("3", "2026-11-14T08:00:00Z", "2h0m0s"),
            )
        }

        val listed = assertIs<VideoListResult.Listed>(videos.pastBroadcasts()).vods

        assertEquals(listOf(2_710_000L, 12_000L, 7_200_000L), listed.map { it.lengthMillis })
        assertEquals("", listed[0].thumbnailUrl)
    }

    @Test
    fun `follows every page and lists newest first`() = runTest {
        signedIn()
        val (videos, http) = videos { request ->
            when (request.url) {
                firstPage -> page(video("1", "2026-11-01T10:00:00Z", "1h"), video("3", "2026-11-14T10:00:00Z", "1h"), cursor = "abc=+/")
                "$firstPage&after=abc%3D%2B%2F" -> page(video("2", "2026-11-07T10:00:00Z", "1h"))
                else -> HttpResponse(404, "{}")
            }
        }

        val listed = assertIs<VideoListResult.Listed>(videos.pastBroadcasts())

        assertEquals(listOf("3", "2", "1"), listed.vods.map { it.id })
        assertEquals(2, http.requests.size)
    }

    @Test
    fun `a video on two pages is listed once`() = runTest {
        // A new broadcast during paging shifts Twitch's pages, so the next page can repeat the last video.
        signedIn()
        val (videos, _) = videos { request ->
            if ("after=" in request.url) {
                page(video("2", "2026-11-07T10:00:00Z", "1h"), video("1", "2026-11-01T10:00:00Z", "1h"))
            } else {
                page(video("3", "2026-11-14T10:00:00Z", "1h"), video("2", "2026-11-07T10:00:00Z", "1h"), cursor = "c")
            }
        }

        assertEquals(listOf("3", "2", "1"), assertIs<VideoListResult.Listed>(videos.pastBroadcasts()).vods.map { it.id })
    }

    @Test
    fun `stops after the page limit even if twitch keeps sending a cursor`() = runTest {
        signedIn()
        val (videos, http) = videos { page(video("1", "2026-11-01T10:00:00Z", "1h"), cursor = "again") }

        assertIs<VideoListResult.Listed>(videos.pastBroadcasts())
        assertEquals(TwitchVideos.MAX_PAGES, http.requests.size)
    }

    @Test
    fun `an expired token is renewed once and the page asked again`() = runTest {
        signedIn()
        val (videos, http) = videos { request ->
            when {
                request.url == TwitchAuth.TOKEN_URL -> tokenOk
                ("Authorization" to "Bearer a1") in request.headers -> HttpResponse(401, """{"status":401}""")
                else -> page(video("1", "2026-11-01T10:00:00Z", "1h"))
            }
        }

        val listed = assertIs<VideoListResult.Listed>(videos.pastBroadcasts())

        assertEquals(listOf("1"), listed.vods.map { it.id })
        assertEquals(listOf(firstPage, TwitchAuth.TOKEN_URL, firstPage), http.requests.map { it.url })
    }

    @Test
    fun `a renewal twitch refuses means access is lost`() = runTest {
        signedIn()
        val (videos, _) = videos { request ->
            if (request.url == TwitchAuth.TOKEN_URL) HttpResponse(400, "{}") else HttpResponse(401, "{}")
        }
        assertEquals(VideoListResult.AccessLost, videos.pastBroadcasts())
    }

    @Test
    fun `still refused after a renewal means access is lost`() = runTest {
        signedIn()
        val (videos, _) = videos { request -> if (request.url == TwitchAuth.TOKEN_URL) tokenOk else HttpResponse(401, "{}") }
        assertEquals(VideoListResult.AccessLost, videos.pastBroadcasts())
    }

    @Test
    fun `not signed in`() = runTest {
        val (videos, http) = videos { page() }
        assertEquals(VideoListResult.NotConnected, videos.pastBroadcasts())
        assertTrue(http.requests.isEmpty())
    }

    @Test
    fun `a sign-in that needs reconnecting or has no channel id means access is lost`() = runTest {
        signedIn(needsReconnect = true)
        assertEquals(VideoListResult.AccessLost, videos { page() }.first.pastBroadcasts())
        signedIn(accountId = null)
        assertEquals(VideoListResult.AccessLost, videos { page() }.first.pastBroadcasts())
    }

    @Test
    fun `offline`() = runTest {
        signedIn()
        val (videos, _) = videos { throw NetworkException("down") }
        assertEquals(VideoListResult.Offline, videos.pastBroadcasts())
    }

    @Test
    fun `other errors fail with twitch's message`() = runTest {
        signedIn()
        assertEquals(
            VideoListResult.Failed("Twitch answered HTTP 503"),
            videos { HttpResponse(503, "") }.first.pastBroadcasts(),
        )
        assertEquals(
            VideoListResult.Failed("Twitch answered HTTP 400: Invalid user_id"),
            videos { HttpResponse(400, """{"status":400,"message":"Invalid user_id"}""") }.first.pastBroadcasts(),
        )
        assertEquals(
            VideoListResult.Failed("unexpected answer from Twitch"),
            videos { HttpResponse(200, "<html>") }.first.pastBroadcasts(),
        )
    }
}
