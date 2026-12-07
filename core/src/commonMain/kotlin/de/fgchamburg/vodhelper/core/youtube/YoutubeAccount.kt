package de.fgchamburg.vodhelper.core.youtube

import de.fgchamburg.vodhelper.core.accounts.Account
import de.fgchamburg.vodhelper.core.accounts.AccountCredential
import de.fgchamburg.vodhelper.core.accounts.AccountStatus
import de.fgchamburg.vodhelper.core.accounts.StoredAccount
import de.fgchamburg.vodhelper.core.twitch.RefreshResult
import de.fgchamburg.vodhelper.core.twitch.TokenResult
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The YouTube account: a [StoredAccount] that renews its Google sign-in on start and notices when access is lost. */
class YoutubeAccount(private val stored: StoredAccount, val auth: YoutubeAuth) : Account by stored {
    companion object {
        const val REFRESH_MARGIN_SECONDS = 300L
    }

    // Refreshes never run in parallel.
    private val lock = Mutex()

    override suspend fun checkStatus(): AccountStatus = lock.withLock {
        val status = stored.status()
        if (status !is AccountStatus.Connected) return status
        val credential = stored.credential() ?: return AccountStatus.NotConnected
        if (!isExpiring(credential)) return status
        refreshToken(credential)
        // Read again after the renewal, which may have been overtaken by a sign-out or a new sign-in.
        stored.status()
    }

    /** A valid access token for an API call, renewed first when it is about to expire. */
    suspend fun accessToken(): TokenResult = lock.withLock {
        val credential = stored.credential() ?: return TokenResult.NotConnected
        if (credential.needsReconnect) return TokenResult.AccessLost
        if (!isExpiring(credential)) return TokenResult.Token(credential.secret)
        refreshToken(credential)
    }

    /** Renews the access token even when it looks fine, e.g. after YouTube answered an API call with 401. */
    suspend fun forceRefresh(): TokenResult = lock.withLock {
        val credential = stored.credential() ?: return TokenResult.NotConnected
        if (credential.needsReconnect) return TokenResult.AccessLost
        refreshToken(credential)
    }

    private fun isExpiring(credential: AccountCredential): Boolean {
        val expiresAt = credential.expiresAtEpochSeconds ?: return true
        return expiresAt <= auth.clock.nowEpochSeconds() + REFRESH_MARGIN_SECONDS
    }

    /**
     * Must be called with [lock] held. Saves the renewed credential, or flags lost access.
     * A sign-out or new sign-in can happen while Google answers (they don't take [lock]); then the
     * answer belongs to a sign-in that is gone, so it is dropped and the current one is used.
     */
    private suspend fun refreshToken(credential: AccountCredential): TokenResult {
        val result = auth.refresh(credential)
        val current = stored.credential()
        if (current != credential) {
            return when {
                current == null -> TokenResult.NotConnected
                current.needsReconnect -> TokenResult.AccessLost
                else -> TokenResult.Token(current.secret)
            }
        }
        return when (result) {
            is RefreshResult.Refreshed -> {
                stored.save(result.credential)
                TokenResult.Token(result.credential.secret)
            }
            RefreshResult.AccessLost -> {
                stored.markNeedsReconnect()
                TokenResult.AccessLost
            }
            RefreshResult.Offline -> TokenResult.Offline
        }
    }
}
