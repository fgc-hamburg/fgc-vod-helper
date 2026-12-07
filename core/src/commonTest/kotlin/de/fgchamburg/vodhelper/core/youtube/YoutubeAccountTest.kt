package de.fgchamburg.vodhelper.core.youtube

import de.fgchamburg.vodhelper.core.Clock
import de.fgchamburg.vodhelper.core.accounts.AccountCredential
import de.fgchamburg.vodhelper.core.accounts.AccountKind
import de.fgchamburg.vodhelper.core.accounts.AccountStatus
import de.fgchamburg.vodhelper.core.accounts.InMemorySecretStore
import de.fgchamburg.vodhelper.core.accounts.StoredAccount
import de.fgchamburg.vodhelper.core.http.FakeHttpClient
import de.fgchamburg.vodhelper.core.http.HttpRequest
import de.fgchamburg.vodhelper.core.http.HttpResponse
import de.fgchamburg.vodhelper.core.http.NetworkException
import de.fgchamburg.vodhelper.core.twitch.TokenResult
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class YoutubeAccountTest {
    private val now = 10_000L
    private val store = InMemorySecretStore()
    private val stored = StoredAccount(AccountKind.YOUTUBE, store, true)

    private fun account(handler: (HttpRequest) -> HttpResponse): Pair<YoutubeAccount, FakeHttpClient> {
        val http = FakeHttpClient(handler)
        return YoutubeAccount(stored, YoutubeAuth("cid", "csec", http, Clock { now })) to http
    }

    private fun signedIn(expiresIn: Long) =
        AccountCredential("FGC Hamburg", "a1", "r1", "UC123", now + expiresIn).also(stored::save)

    @Test
    fun `on start an expired sign-in is renewed and keeps its refresh token`() = runTest {
        // An app restart after more than an hour: Google's access token has expired.
        val before = signedIn(-60)
        val (account, _) = account { HttpResponse(200, """{"access_token":"a2","expires_in":3599}""") }

        assertEquals(AccountStatus.Connected("FGC Hamburg"), account.checkStatus())
        assertEquals(before.copy(secret = "a2", expiresAtEpochSeconds = now + 3599), stored.credential())
    }

    @Test
    fun `a fresh sign-in is not renewed`() = runTest {
        signedIn(3_000)
        val (account, http) = account { error("no request expected") }

        assertEquals(AccountStatus.Connected("FGC Hamburg"), account.checkStatus())
        assertEquals(0, http.requests.size)
    }

    @Test
    fun `revoked access asks to reconnect and keeps the name`() = runTest {
        signedIn(0)
        val (account, _) = account { HttpResponse(400, """{"error":"invalid_grant"}""") }

        assertEquals(AccountStatus.NeedsReconnect("FGC Hamburg"), account.checkStatus())
        assertEquals(AccountStatus.NeedsReconnect("FGC Hamburg"), stored.status())
    }

    @Test
    fun `offline keeps the account connected`() = runTest {
        val before = signedIn(0)
        val (account, _) = account { throw NetworkException("down") }

        assertEquals(AccountStatus.Connected("FGC Hamburg"), account.checkStatus())
        assertEquals(before, stored.credential())
    }

    @Test
    fun `sign-out while google answers is not undone`() = runTest {
        signedIn(0)
        val (account, _) = account {
            stored.signOut()
            HttpResponse(200, """{"access_token":"a2","expires_in":3599}""")
        }

        assertEquals(AccountStatus.NotConnected, account.checkStatus())
        assertEquals(null, stored.credential())
    }

    @Test
    fun `not connected asks nothing`() = runTest {
        val (account, http) = account { error("no request expected") }
        assertEquals(AccountStatus.NotConnected, account.checkStatus())
        assertEquals(0, http.requests.size)
    }

    @Test
    fun `a fresh access token is used as is`() = runTest {
        signedIn(3_000)
        val (account, http) = account { error("no request expected") }

        assertEquals(TokenResult.Token("a1"), account.accessToken())
        assertEquals(0, http.requests.size)
    }

    @Test
    fun `an expiring access token is renewed and saved`() = runTest {
        val before = signedIn(60)
        val (account, http) = account { HttpResponse(200, """{"access_token":"a2","expires_in":3599}""") }

        assertEquals(TokenResult.Token("a2"), account.accessToken())
        assertEquals(1, http.requests.size)
        assertEquals(before.copy(secret = "a2", expiresAtEpochSeconds = now + 3599), stored.credential())
    }

    @Test
    fun `force refresh renews a fresh token`() = runTest {
        val before = signedIn(3_000)
        val (account, http) = account { HttpResponse(200, """{"access_token":"a2","expires_in":3599}""") }

        assertEquals(TokenResult.Token("a2"), account.forceRefresh())
        assertEquals(1, http.requests.size)
        assertEquals(before.copy(secret = "a2", expiresAtEpochSeconds = now + 3599), stored.credential())
    }

    @Test
    fun `revoked access while renewing asks to reconnect`() = runTest {
        signedIn(0)
        val (account, _) = account { HttpResponse(400, """{"error":"invalid_grant"}""") }

        assertEquals(TokenResult.AccessLost, account.accessToken())
        assertEquals(AccountStatus.NeedsReconnect("FGC Hamburg"), stored.status())
    }

    @Test
    fun `no sign-in gives not connected`() = runTest {
        val (account, http) = account { error("no request expected") }

        assertEquals(TokenResult.NotConnected, account.accessToken())
        assertEquals(TokenResult.NotConnected, account.forceRefresh())
        assertEquals(0, http.requests.size)
    }

    @Test
    fun `offline renewal gives offline`() = runTest {
        val before = signedIn(0)
        val (account, _) = account { throw NetworkException("down") }

        assertEquals(TokenResult.Offline, account.accessToken())
        assertEquals(before, stored.credential())
    }
}
