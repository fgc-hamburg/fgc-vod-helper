package de.fgchamburg.vodhelper.core.accounts

import de.fgchamburg.vodhelper.core.AppInfo
import de.fgchamburg.vodhelper.core.twitch.TwitchAccount
import de.fgchamburg.vodhelper.core.twitch.TwitchAuth
import kotlin.coroutines.cancellation.CancellationException

object Accounts {
    /** All accounts, in [AccountKind] order. Twitch renews its sign-in itself when [twitchAuth] is given. */
    fun create(info: AppInfo, store: SecretStore, twitchAuth: TwitchAuth? = null): List<Account> =
        AccountKind.entries.map { kind ->
            val configured = when (kind) {
                AccountKind.TWITCH -> info.twitchConfigured
                AccountKind.STARTGG -> true
                AccountKind.YOUTUBE -> info.youtubeConfigured
            }
            val stored = StoredAccount(kind, store, configured)
            if (kind == AccountKind.TWITCH && twitchAuth != null) TwitchAccount(stored, twitchAuth) else stored
        }

    /** Each account's stored status, read without the network. An unreadable password store shows "not connected". */
    fun localStatuses(accounts: List<Account>): Map<AccountKind, AccountStatus> =
        accounts.associate { it.kind to orNotConnected { it.status() } }

    /** Like [localStatuses], but each account may ask its service. Cancelling stops the check. */
    suspend fun checkedStatuses(accounts: List<Account>): Map<AccountKind, AccountStatus> =
        accounts.associate { it.kind to orNotConnected { it.checkStatus() } }

    private inline fun orNotConnected(read: () -> AccountStatus): AccountStatus =
        try {
            read()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AccountStatus.NotConnected
        }
}
