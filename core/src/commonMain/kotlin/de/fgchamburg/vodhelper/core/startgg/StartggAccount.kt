package de.fgchamburg.vodhelper.core.startgg

import de.fgchamburg.vodhelper.core.accounts.Account
import de.fgchamburg.vodhelper.core.accounts.AccountCredential
import de.fgchamburg.vodhelper.core.accounts.AccountStatus
import de.fgchamburg.vodhelper.core.accounts.StoredAccount
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.cancellation.CancellationException

/** The start.gg account: a [StoredAccount] holding a personal token, checked with start.gg before saving and on start. */
class StartggAccount(private val stored: StoredAccount, val api: StartggApi) : Account by stored {
    // Saving a new token and flagging the old one as lost never interleave. start.gg is asked outside it.
    private val lock = Mutex()

    /** Checks [token] with start.gg and saves it only when start.gg accepts it. */
    suspend fun connect(token: String): StartggConnectState {
        val trimmed = token.trim()
        return when (val user = api.currentUser(trimmed)) {
            is UserResult.Found -> {
                try {
                    lock.withLock { stored.save(AccountCredential(user.name, trimmed, accountId = user.id)) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    return StartggConnectState.Entering(StartggMessages.saveFailed(e.message ?: "unknown error"))
                }
                StartggConnectState.Connected(user.name)
            }
            UserResult.Rejected -> StartggConnectState.Entering(StartggMessages.REJECTED)
            UserResult.Offline -> StartggConnectState.Entering(StartggMessages.OFFLINE)
            is UserResult.Failed -> StartggConnectState.Entering(StartggMessages.failed(user.reason))
        }
    }

    /** Asks start.gg whether the stored token still works. Only a refused token counts as lost access. */
    override suspend fun checkStatus(): AccountStatus {
        val status = stored.status()
        if (status !is AccountStatus.Connected) return status
        val credential = stored.credential() ?: return AccountStatus.NotConnected
        if (api.currentUser(credential.secret) == UserResult.Rejected) {
            lock.withLock {
                // Only when nobody saved a new token while start.gg answered.
                if (stored.credential() == credential) stored.markNeedsReconnect()
            }
        }
        return stored.status()
    }
}
