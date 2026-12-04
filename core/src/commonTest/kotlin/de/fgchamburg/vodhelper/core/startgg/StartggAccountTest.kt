package de.fgchamburg.vodhelper.core.startgg

import de.fgchamburg.vodhelper.core.accounts.AccountCredential
import de.fgchamburg.vodhelper.core.accounts.AccountKind
import de.fgchamburg.vodhelper.core.accounts.AccountStatus
import de.fgchamburg.vodhelper.core.accounts.InMemorySecretStore
import de.fgchamburg.vodhelper.core.accounts.SecretStore
import de.fgchamburg.vodhelper.core.accounts.StoredAccount
import de.fgchamburg.vodhelper.core.http.FakeHttpClient
import de.fgchamburg.vodhelper.core.http.HttpRequest
import de.fgchamburg.vodhelper.core.http.HttpResponse
import de.fgchamburg.vodhelper.core.http.NetworkException
import de.fgchamburg.vodhelper.core.project.MatchDetails
import de.fgchamburg.vodhelper.core.project.StartggEvent
import de.fgchamburg.vodhelper.core.project.StartggSet
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StartggAccountTest {
    private val store = InMemorySecretStore()
    private val stored = StoredAccount(AccountKind.STARTGG, store, true)
    private val found = HttpResponse(200, """{"data":{"currentUser":{"id":"42","slug":"user/abc","player":{"gamerTag":"Renato"}}}}""")
    private val rejected = HttpResponse(400, """{"success":false,"message":"Invalid authentication token"}""")

    private fun account(handler: (HttpRequest) -> HttpResponse): Pair<StartggAccount, FakeHttpClient> {
        val http = FakeHttpClient(handler)
        return StartggAccount(stored, StartggApi(http)) to http
    }

    @Test
    fun `connect saves the token only after start gg accepts it`() = runTest {
        val (account, http) = account { found }

        assertEquals(StartggConnectState.Connected("Renato"), account.connect("  tok-123\n"))

        assertEquals("Bearer tok-123", http.requests.single().headers.toMap()["Authorization"])
        assertEquals(AccountCredential("Renato", "tok-123", accountId = "42"), stored.credential())
        assertEquals(AccountStatus.Connected("Renato"), account.status())
    }

    @Test
    fun `rejected token is not saved`() = runTest {
        val (account, _) = account { rejected }
        assertEquals(StartggConnectState.Entering(StartggMessages.REJECTED), account.connect("wrong"))
        assertNull(stored.credential())
    }

    @Test
    fun `offline token is not saved`() = runTest {
        val (account, _) = account { throw NetworkException("down") }
        assertEquals(StartggConnectState.Entering(StartggMessages.OFFLINE), account.connect("tok"))
        assertNull(stored.credential())
    }

    @Test
    fun `other failures show the reason`() = runTest {
        val (account, _) = account { HttpResponse(503, "") }
        assertEquals(
            StartggConnectState.Entering("Couldn't check the token with start.gg: HTTP 503"),
            account.connect("tok"),
        )
    }

    @Test
    fun `a token that can't be stored says so`() = runTest {
        val locked = object : SecretStore {
            override fun get(key: String): String? = null
            override fun put(key: String, value: String) = error("password store locked")
            override fun delete(key: String) = Unit
        }
        val account = StartggAccount(StoredAccount(AccountKind.STARTGG, locked, true), StartggApi(FakeHttpClient { found }))
        assertEquals(
            StartggConnectState.Entering("start.gg accepted the token, but it couldn't be saved: password store locked"),
            account.connect("tok"),
        )
    }

    @Test
    fun `reconnect replaces a token that stopped working`() = runTest {
        stored.save(AccountCredential("Old", "old-tok", accountId = "42", needsReconnect = true))
        val (account, _) = account { found }

        account.connect("new-tok")

        assertEquals(AccountCredential("Renato", "new-tok", accountId = "42"), stored.credential())
        assertEquals(AccountStatus.Connected("Renato"), account.status())
    }

    @Test
    fun `check status keeps a working token connected`() = runTest {
        stored.save(AccountCredential("Renato", "tok", accountId = "42"))
        val (account, http) = account { found }

        assertEquals(AccountStatus.Connected("Renato"), account.checkStatus())
        assertEquals("Bearer tok", http.requests.single().headers.toMap()["Authorization"])
    }

    @Test
    fun `rejected token on start needs reconnect`() = runTest {
        stored.save(AccountCredential("Renato", "tok", accountId = "42"))
        val (account, _) = account { rejected }

        assertEquals(AccountStatus.NeedsReconnect("Renato"), account.checkStatus())
        assertTrue(stored.credential()!!.needsReconnect)
        assertEquals("tok", stored.credential()!!.secret)
    }

    @Test
    fun `offline keeps the account connected`() = runTest {
        stored.save(AccountCredential("Renato", "tok", accountId = "42"))
        val (offline, _) = account { throw NetworkException("down") }
        assertEquals(AccountStatus.Connected("Renato"), offline.checkStatus())
        val (down, _) = account { HttpResponse(502, "") }
        assertEquals(AccountStatus.Connected("Renato"), down.checkStatus())
        assertEquals(false, stored.credential()!!.needsReconnect)
    }

    @Test
    fun `not connected makes no requests`() = runTest {
        val (account, http) = account { found }
        assertEquals(AccountStatus.NotConnected, account.checkStatus())
        assertEquals(0, http.requests.size)
    }

    @Test
    fun `a new token saved during the check is kept`() = runTest {
        stored.save(AccountCredential("Renato", "old", accountId = "42"))
        val (account, _) = account {
            // The user pastes a new token while start.gg answers the check of the old one.
            stored.save(AccountCredential("Renato", "new", accountId = "42"))
            rejected
        }

        assertEquals(AccountStatus.Connected("Renato"), account.checkStatus())
        assertEquals(AccountCredential("Renato", "new", accountId = "42"), stored.credential())
    }

    private val eventLink = "https://www.start.gg/tournament/t/event/e/overview"
    private val event = HttpResponse(
        200,
        """{"data":{"event":{"id":7,"name":"SF6","tournament":{"name":"Weekly"},"videogame":{"name":"SF6"}}}}""",
    )
    private val sets = HttpResponse(
        200,
        """{"data":{"event":{"sets":{"pageInfo":{"totalPages":1},"nodes":[{"id":101,"fullRoundText":"Winners Final",""" +
            """"slots":[{"entrant":{"id":11,"name":"Alice"}},{"entrant":{"id":12,"name":"Bob"}}]}]}}}}""",
    )

    private fun startgg(request: HttpRequest) = if ("query EventSets" in request.body!!) sets else event

    @Test
    fun `load event uses the stored token`() = runTest {
        stored.save(AccountCredential("Renato", "tok", accountId = "42"))
        val (account, http) = account(::startgg)

        val loaded = account.loadEvent(eventLink)

        assertEquals(
            EventLoad.Loaded(
                StartggEvent(
                    "https://www.start.gg/tournament/t/event/e",
                    "Weekly – SF6",
                    listOf(StartggSet("101", MatchDetails("SF6", "Winners Final", "Alice", "Bob"))),
                ),
            ),
            loaded,
        )
        assertEquals(listOf("Bearer tok", "Bearer tok"), http.requests.map { it.headers.toMap()["Authorization"] })
    }

    @Test
    fun `load event refuses a link that isn't an event`() = runTest {
        stored.save(AccountCredential("Renato", "tok", accountId = "42"))
        val (account, http) = account(::startgg)
        assertEquals(EventLoad.Failed(StartggMessages.NOT_AN_EVENT_LINK), account.loadEvent("https://www.start.gg/tournament/t"))
        assertEquals(0, http.requests.size)
    }

    @Test
    fun `load event without a token asks to connect`() = runTest {
        val (account, http) = account(::startgg)
        assertEquals(EventLoad.Failed(StartggMessages.NOT_CONNECTED), account.loadEvent(eventLink))
        assertEquals(0, http.requests.size)
    }

    @Test
    fun `a token already flagged as lost asks to reconnect without asking start gg`() = runTest {
        stored.save(AccountCredential("Renato", "tok", accountId = "42", needsReconnect = true))
        val (account, http) = account(::startgg)
        assertEquals(EventLoad.Failed(StartggMessages.TOKEN_LOST), account.loadEvent(eventLink))
        assertEquals(0, http.requests.size)
    }

    @Test
    fun `a refused token while loading asks to reconnect`() = runTest {
        stored.save(AccountCredential("Renato", "tok", accountId = "42"))
        val (account, _) = account { rejected }

        assertEquals(EventLoad.Failed(StartggMessages.TOKEN_LOST), account.loadEvent(eventLink))
        assertEquals(AccountStatus.NeedsReconnect("Renato"), account.status())
        assertEquals("tok", stored.credential()!!.secret)
    }

    @Test
    fun `offline while loading keeps the account connected`() = runTest {
        stored.save(AccountCredential("Renato", "tok", accountId = "42"))
        val (account, _) = account { throw NetworkException("down") }

        assertEquals(EventLoad.Failed(StartggMessages.LOAD_OFFLINE), account.loadEvent(eventLink))
        assertEquals(AccountStatus.Connected("Renato"), account.status())
    }

    @Test
    fun `an event start gg doesn't know is not found`() = runTest {
        stored.save(AccountCredential("Renato", "tok", accountId = "42"))
        val (account, _) = account { HttpResponse(200, """{"data":{"event":null}}""") }
        assertEquals(EventLoad.Failed(StartggMessages.EVENT_NOT_FOUND), account.loadEvent(eventLink))
    }

    @Test
    fun `other load failures show the reason`() = runTest {
        stored.save(AccountCredential("Renato", "tok", accountId = "42"))
        val (account, _) = account { HttpResponse(503, "") }
        assertEquals(EventLoad.Failed("Couldn't load the matches from start.gg: HTTP 503"), account.loadEvent(eventLink))
    }
}
