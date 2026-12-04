package de.fgchamburg.vodhelper.core.youtube

import de.fgchamburg.vodhelper.core.Clock
import de.fgchamburg.vodhelper.core.accounts.AccountKind
import de.fgchamburg.vodhelper.core.accounts.AccountStatus
import de.fgchamburg.vodhelper.core.accounts.InMemorySecretStore
import de.fgchamburg.vodhelper.core.accounts.StoredAccount
import de.fgchamburg.vodhelper.core.http.FakeHttpClient
import de.fgchamburg.vodhelper.core.http.HttpResponse
import de.fgchamburg.vodhelper.core.http.NetworkException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class YoutubeSignInTest {
    private val stored = StoredAccount(AccountKind.YOUTUBE, InMemorySecretStore(), true)
    private var offline = false
    private val http = FakeHttpClient { req ->
        if (offline) throw NetworkException("down")
        if (req.url == YoutubeAuth.TOKEN_URL) {
            HttpResponse(200, """{"access_token":"acc","expires_in":3599,"refresh_token":"ref"}""")
        } else {
            HttpResponse(200, """{"items":[{"id":"UC1","snippet":{"title":"FGC Hamburg"}}]}""")
        }
    }
    private val account = YoutubeAccount(stored, YoutubeAuth("cid", "csec", http, Clock { 0 }))
    private val secrets = object : SignInSecrets {
        override fun codeVerifier() = "verif"
        override fun codeChallenge(verifier: String) = "chal-$verifier"
        override fun state() = "st"
    }

    private class FakeListener(private val answer: Redirect?) : LoopbackListener {
        override val redirectUri = "http://127.0.0.1:5000"
        val responses = mutableListOf<Boolean>()
        var closed = false
        val waiting = CompletableDeferred<Redirect>()
        override suspend fun awaitRedirect() = answer ?: waiting.await()
        override fun respond(success: Boolean) { responses += success }
        override fun close() { closed = true }
    }

    private val opened = mutableListOf<String>()
    private val states = mutableListOf<YoutubeSignInState>()

    private suspend fun signIn(listener: FakeListener) =
        YoutubeSignIn(account, secrets, { listener }, { opened += it }).run { states += it }

    private val consentUrl = YoutubeAuth("cid", "csec", http, Clock { 0 }).consentUrl("http://127.0.0.1:5000", "chal-verif", "st")

    @Test
    fun `opens google sign-in and saves the channel when the browser comes back`() = runTest {
        val listener = FakeListener(Redirect("code1", "st", null))
        signIn(listener)

        assertEquals(
            listOf(
                YoutubeSignInState.Starting,
                YoutubeSignInState.WaitingForBrowser(consentUrl),
                YoutubeSignInState.Connected("FGC Hamburg"),
            ),
            states,
        )
        assertEquals(listOf(consentUrl), opened)
        assertEquals(AccountStatus.Connected("FGC Hamburg"), stored.status())
        assertEquals(listOf(true), listener.responses)
        assertTrue(listener.closed)
        assertTrue("code=code1" in http.requests[0].body!!)
        assertTrue("code_verifier=verif" in http.requests[0].body!!)
    }

    @Test
    fun `a redirect for another sign-in is refused`() = runTest {
        val listener = FakeListener(Redirect("code1", "other", null))
        signIn(listener)

        assertEquals(
            YoutubeSignInState.Failed(YoutubeMessages.failed("the answer from the browser didn't match this sign-in")),
            states.last(),
        )
        assertEquals(0, http.requests.size)
        assertEquals(listOf(false), listener.responses)
        assertEquals(AccountStatus.NotConnected, stored.status())
    }

    @Test
    fun `declining on google says so`() = runTest {
        signIn(FakeListener(Redirect(null, "st", "access_denied")))
        assertEquals(YoutubeSignInState.Failed(YoutubeMessages.DENIED), states.last())
    }

    @Test
    fun `offline during the exchange says so`() = runTest {
        offline = true
        signIn(FakeListener(Redirect("code1", "st", null)))
        assertEquals(YoutubeSignInState.Failed(YoutubeMessages.OFFLINE), states.last())
    }

    @Test
    fun `a listener that can't start fails`() = runTest {
        YoutubeSignIn(account, secrets, { error("no free port") }, { opened += it }).run { states += it }
        assertEquals(YoutubeSignInState.Failed(YoutubeMessages.failed("couldn't start the sign-in (no free port)")), states.last())
        assertEquals(emptyList(), opened)
    }

    @Test
    fun `cancelling closes the listener`() = runTest {
        val listener = FakeListener(null)
        val job = launch { signIn(listener) }
        runCurrent()
        job.cancel()
        job.join()
        assertTrue(listener.closed)
        assertEquals(AccountStatus.NotConnected, stored.status())
    }
}
