package de.fgchamburg.vodhelper.core.youtube

import de.fgchamburg.vodhelper.core.Clock
import de.fgchamburg.vodhelper.core.accounts.AccountCredential
import de.fgchamburg.vodhelper.core.http.FakeHttpClient
import de.fgchamburg.vodhelper.core.http.HttpRequest
import de.fgchamburg.vodhelper.core.http.HttpResponse
import de.fgchamburg.vodhelper.core.http.NetworkException
import de.fgchamburg.vodhelper.core.twitch.RefreshResult
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class YoutubeAuthTest {
    private val clock = Clock { 1_000L }
    private val redirect = "http://127.0.0.1:5000"
    private val tokenOk = HttpResponse(200, """{"access_token":"acc","expires_in":3599,"refresh_token":"ref","scope":"x"}""")
    private val channelOk = HttpResponse(
        200,
        """{"items":[{"id":"UC123","snippet":{"title":"FGC Hamburg","description":"d"}}]}""",
    )

    private fun auth(handler: (HttpRequest) -> HttpResponse) = FakeHttpClient(handler).let { YoutubeAuth("cid", "csec", it, clock) to it }

    @Test
    fun `consent url asks for upload and channel name with pkce`() {
        val (auth, _) = auth { error("no request expected") }
        assertEquals(
            "https://accounts.google.com/o/oauth2/v2/auth?client_id=cid" +
                "&redirect_uri=http%3A%2F%2F127.0.0.1%3A5000&response_type=code" +
                "&scope=https%3A%2F%2Fwww.googleapis.com%2Fauth%2Fyoutube.upload%20" +
                "https%3A%2F%2Fwww.googleapis.com%2Fauth%2Fyoutube.readonly" +
                "&code_challenge=chal&code_challenge_method=S256&state=st&access_type=offline&prompt=consent",
            auth.consentUrl(redirect, "chal", "st"),
        )
    }

    @Test
    fun `exchange sends the code and verifier and reads the channel title`() = runTest {
        val (auth, http) = auth { if (it.url == YoutubeAuth.TOKEN_URL) tokenOk else channelOk }

        val result = auth.exchange("the/code", "verif", redirect)

        assertEquals(
            ExchangeResult.Connected(AccountCredential("FGC Hamburg", "acc", "ref", "UC123", 1_000 + 3599)),
            result,
        )
        assertEquals(
            "code=the%2Fcode&client_id=cid&client_secret=csec&redirect_uri=http%3A%2F%2F127.0.0.1%3A5000" +
                "&grant_type=authorization_code&code_verifier=verif",
            http.requests[0].body,
        )
        assertEquals(YoutubeAuth.CHANNELS_URL, http.requests[1].url)
        assertEquals(listOf("Authorization" to "Bearer acc"), http.requests[1].headers)
    }

    @Test
    fun `exchange without a channel fails`() = runTest {
        val (auth, _) = auth { if (it.url == YoutubeAuth.TOKEN_URL) tokenOk else HttpResponse(200, """{"items":[]}""") }
        assertEquals(ExchangeResult.Failed(YoutubeMessages.NO_CHANNEL), auth.exchange("c", "v", redirect))
    }

    @Test
    fun `exchange reports google's error`() = runTest {
        val (auth, _) = auth {
            HttpResponse(400, """{"error":"invalid_grant","error_description":"Bad Request"}""")
        }
        assertEquals(ExchangeResult.Failed("Bad Request"), auth.exchange("c", "v", redirect))
    }

    @Test
    fun `exchange offline`() = runTest {
        val (auth, _) = auth { throw NetworkException("down") }
        assertEquals(ExchangeResult.Offline, auth.exchange("c", "v", redirect))
    }

    private val signedIn = AccountCredential("FGC Hamburg", "old", "ref", "UC123", 10)

    @Test
    fun `refresh keeps the refresh token when google sends none`() = runTest {
        val (auth, http) = auth { HttpResponse(200, """{"access_token":"new","expires_in":3599}""") }

        assertEquals(
            RefreshResult.Refreshed(signedIn.copy(secret = "new", expiresAtEpochSeconds = 1_000 + 3599)),
            auth.refresh(signedIn),
        )
        assertEquals("client_id=cid&client_secret=csec&grant_type=refresh_token&refresh_token=ref", http.requests[0].body)
    }

    @Test
    fun `refresh stores a new refresh token when google sends one`() = runTest {
        val (auth, _) = auth { tokenOk }
        assertEquals(
            RefreshResult.Refreshed(signedIn.copy(secret = "acc", refreshSecret = "ref", expiresAtEpochSeconds = 4_599)),
            auth.refresh(signedIn.copy(refreshSecret = "older")),
        )
    }

    @Test
    fun `revoked refresh is access lost`() = runTest {
        val (auth, _) = auth { HttpResponse(400, """{"error":"invalid_grant","error_description":"Token has been expired or revoked."}""") }
        assertEquals(RefreshResult.AccessLost, auth.refresh(signedIn))
    }

    @Test
    fun `refresh server error and network error are offline`() = runTest {
        assertEquals(RefreshResult.Offline, auth { HttpResponse(503, "") }.first.refresh(signedIn))
        assertEquals(RefreshResult.Offline, auth { throw NetworkException("down") }.first.refresh(signedIn))
    }
}
