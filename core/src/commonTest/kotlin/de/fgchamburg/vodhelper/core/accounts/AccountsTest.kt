package de.fgchamburg.vodhelper.core.accounts

import de.fgchamburg.vodhelper.core.AppInfo
import kotlin.test.Test
import de.fgchamburg.vodhelper.core.Clock
import de.fgchamburg.vodhelper.core.http.FakeHttpClient
import de.fgchamburg.vodhelper.core.http.HttpResponse
import de.fgchamburg.vodhelper.core.startgg.StartggAccount
import de.fgchamburg.vodhelper.core.startgg.StartggApi
import de.fgchamburg.vodhelper.core.twitch.TwitchAccount
import de.fgchamburg.vodhelper.core.twitch.TwitchAuth
import de.fgchamburg.vodhelper.core.youtube.YoutubeAccount
import de.fgchamburg.vodhelper.core.youtube.YoutubeAuth
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.assertEquals
import kotlin.test.assertIs

@OptIn(ExperimentalCoroutinesApi::class)
class AccountsTest {
    private fun statuses(info: AppInfo) = Accounts.create(info, InMemorySecretStore()).associate { it.kind to it.status() }

    @Test
    fun `creates all three accounts in order`() {
        val accounts = Accounts.create(AppInfo.from("1.0.0"), InMemorySecretStore())
        assertEquals(listOf(AccountKind.TWITCH, AccountKind.STARTGG, AccountKind.YOUTUBE), accounts.map { it.kind })
    }

    @Test
    fun `twitch is not configured without its client id`() {
        assertEquals(AccountStatus.NotConfigured, statuses(AppInfo.from("1.0.0"))[AccountKind.TWITCH])
        assertEquals(AccountStatus.NotConnected, statuses(AppInfo.from("1.0.0", twitchClientId = "id"))[AccountKind.TWITCH])
    }

    @Test
    fun `youtube is not configured without google keys`() {
        assertEquals(AccountStatus.NotConfigured, statuses(AppInfo.from("1.0.0", googleClientId = "id"))[AccountKind.YOUTUBE])
        assertEquals(
            AccountStatus.NotConnected,
            statuses(AppInfo.from("1.0.0", googleClientId = "id", googleClientSecret = "s"))[AccountKind.YOUTUBE],
        )
    }

    @Test
    fun `start gg is always configured`() {
        assertEquals(AccountStatus.NotConnected, statuses(AppInfo.from("1.0.0"))[AccountKind.STARTGG])
    }

    @Test
    fun `twitch uses the twitch account when sign-in is available`() {
        val auth = TwitchAuth("id", FakeHttpClient { HttpResponse(200, "{}") }, Clock { 0L })
        val accounts = Accounts.create(AppInfo.from("1.0.0", twitchClientId = "id"), InMemorySecretStore(), auth)
        assertIs<TwitchAccount>(accounts.first())
    }

    @Test
    fun `without sign-in twitch stays a stored account`() {
        val accounts = Accounts.create(AppInfo.from("1.0.0", twitchClientId = "id"), InMemorySecretStore())
        assertIs<StoredAccount>(accounts.first())
    }

    @Test
    fun `start gg checks tokens when its api is given`() {
        val api = StartggApi(FakeHttpClient { HttpResponse(200, "{}") })
        val accounts = Accounts.create(AppInfo.from("1.0.0"), InMemorySecretStore(), startggApi = api)
        assertIs<StartggAccount>(accounts[1])
        assertIs<StoredAccount>(Accounts.create(AppInfo.from("1.0.0"), InMemorySecretStore())[1])
    }

    @Test
    fun `youtube renews its sign-in when google sign-in is given`() {
        val auth = YoutubeAuth("id", "secret", FakeHttpClient { HttpResponse(200, "{}") }, Clock { 0L })
        val info = AppInfo.from("1.0.0", googleClientId = "id", googleClientSecret = "secret")
        assertIs<YoutubeAccount>(Accounts.create(info, InMemorySecretStore(), youtubeAuth = auth)[2])
        assertIs<StoredAccount>(Accounts.create(info, InMemorySecretStore())[2])
    }

    private val broken = object : SecretStore {
        override fun get(key: String): String = error("password store locked")
        override fun put(key: String, value: String) = error("password store locked")
        override fun delete(key: String) = error("password store locked")
    }

    @Test
    fun `local statuses read the stored sign-ins`() {
        val store = InMemorySecretStore()
        val accounts = Accounts.create(AppInfo.from("1.0.0"), store)
        accounts[1].save(AccountCredential("FGC", "secret"))
        assertEquals(
            mapOf(
                AccountKind.TWITCH to AccountStatus.NotConfigured,
                AccountKind.STARTGG to AccountStatus.Connected("FGC"),
                AccountKind.YOUTUBE to AccountStatus.NotConfigured,
            ),
            Accounts.localStatuses(accounts),
        )
    }

    @Test
    fun `an unreadable password store shows accounts as not connected`() = runTest {
        val accounts = Accounts.create(AppInfo.from("1.0.0", twitchClientId = "id"), broken)
        assertEquals(AccountStatus.NotConnected, Accounts.localStatuses(accounts)[AccountKind.TWITCH])
        assertEquals(AccountStatus.NotConnected, Accounts.checkedStatuses(accounts)[AccountKind.TWITCH])
    }

    @Test
    fun `cancelling the status check stops it`() = runTest {
        val (first, second) = Accounts.create(AppInfo.from("1.0.0"), InMemorySecretStore())
        var laterChecks = 0
        val hanging = object : Account by first {
            override suspend fun checkStatus(): AccountStatus = awaitCancellation()
        }
        val later = object : Account by second {
            override suspend fun checkStatus(): AccountStatus {
                laterChecks++
                return status()
            }
        }
        val job = launch { Accounts.checkedStatuses(listOf(hanging, later)) }
        runCurrent()
        job.cancel()
        job.join()
        assertEquals(0, laterChecks)
    }
}
