package de.fgchamburg.vodhelper.core.youtube

import de.fgchamburg.vodhelper.core.accounts.Account
import de.fgchamburg.vodhelper.core.accounts.AccountCredential
import de.fgchamburg.vodhelper.core.accounts.AccountStatus
import de.fgchamburg.vodhelper.core.accounts.StoredAccount
import de.fgchamburg.vodhelper.core.twitch.RefreshResult
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The YouTube account: a [StoredAccount] that renews its Google sign-in on start and notices when access is lost. */
class YoutubeAccount(private val stored: StoredAccount, val auth: YoutubeAuth) : Account by stored {
    companion object {
        const val REFRESH_MARGIN_SECONDS = 300L
    }

    private val lock = Mutex()

    override suspend fun checkStatus(): AccountStatus = lock.withLock {
        val status = stored.status()
        if (status !is AccountStatus.Connected) return status
        val credential = stored.credential() ?: return AccountStatus.NotConnected
        if (!isExpiring(credential)) return status
        val result = auth.refresh(credential)
        // A sign-out or new sign-in while Google answered wins; this answer belongs to a sign-in that is gone.
        if (stored.credential() != credential) return stored.status()
        when (result) {
            is RefreshResult.Refreshed -> stored.save(result.credential)
            RefreshResult.AccessLost -> stored.markNeedsReconnect()
            RefreshResult.Offline -> Unit
        }
        stored.status()
    }

    private fun isExpiring(credential: AccountCredential): Boolean {
        val expiresAt = credential.expiresAtEpochSeconds ?: return true
        return expiresAt <= auth.clock.nowEpochSeconds() + REFRESH_MARGIN_SECONDS
    }
}
