package de.fgchamburg.vodhelper.core.startgg

import de.fgchamburg.vodhelper.core.accounts.Account
import de.fgchamburg.vodhelper.core.accounts.AccountCredential
import de.fgchamburg.vodhelper.core.accounts.AccountStatus
import de.fgchamburg.vodhelper.core.accounts.StoredAccount
import de.fgchamburg.vodhelper.core.project.StartggEvent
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
        if (api.currentUser(credential.secret) == UserResult.Rejected) markLost(credential)
        return stored.status()
    }

    /** Loads the event at [link] with the stored token. A refused token is flagged, like in [checkStatus]. */
    suspend fun loadEvent(link: String): EventLoad {
        val slug = StartggEventLink.slug(link) ?: return EventLoad.Failed(StartggMessages.NOT_AN_EVENT_LINK)
        val credential = stored.credential() ?: return EventLoad.Failed(StartggMessages.NOT_CONNECTED)
        if (credential.needsReconnect) return EventLoad.Failed(StartggMessages.TOKEN_LOST)
        return when (val result = api.event(credential.secret, slug)) {
            is EventResult.Loaded -> EventLoad.Loaded(result.event)
            EventResult.NotFound -> EventLoad.Failed(StartggMessages.EVENT_NOT_FOUND)
            EventResult.Rejected -> {
                markLost(credential)
                EventLoad.Failed(StartggMessages.TOKEN_LOST)
            }
            EventResult.Offline -> EventLoad.Failed(StartggMessages.LOAD_OFFLINE)
            is EventResult.Failed -> EventLoad.Failed(StartggMessages.loadFailed(result.reason))
        }
    }

    private suspend fun markLost(credential: AccountCredential) {
        lock.withLock {
            // Only when nobody saved a new token while start.gg answered.
            if (stored.credential() == credential) stored.markNeedsReconnect()
        }
    }
}

/** The result of loading an event's matches; [Failed.message] is ready to show. */
sealed interface EventLoad {
    data class Loaded(val event: StartggEvent) : EventLoad
    data class Failed(val message: String) : EventLoad
}
