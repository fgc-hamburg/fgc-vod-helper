package de.fgchamburg.vodhelper.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import de.fgchamburg.vodhelper.core.accounts.Account
import de.fgchamburg.vodhelper.core.startgg.StartggAccount
import de.fgchamburg.vodhelper.core.startgg.StartggConnectState
import de.fgchamburg.vodhelper.core.twitch.TwitchAccount
import de.fgchamburg.vodhelper.core.twitch.TwitchSignIn
import de.fgchamburg.vodhelper.core.twitch.TwitchSignInState
import de.fgchamburg.vodhelper.core.youtube.JdkLoopbackListener
import de.fgchamburg.vodhelper.core.youtube.SecureSignInSecrets
import de.fgchamburg.vodhelper.core.youtube.YoutubeAccount
import de.fgchamburg.vodhelper.core.youtube.YoutubeSignIn
import de.fgchamburg.vodhelper.core.youtube.YoutubeSignInState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The sign-in dialog for [account]. An account without a sign-in flow (only in tests, or a build without
 * the service's keys, which shows no Connect button) closes at once.
 * [onSignedIn] runs when a sign-in that went through the browser finished, so the app can come back to the front.
 */
@Composable
fun ConnectDialog(account: Account?, openBrowser: BrowserOpener, onSignedIn: () -> Unit = {}, onClose: () -> Unit) {
    when (account) {
        is TwitchAccount -> TwitchConnect(account, openBrowser, onClose)
        is StartggAccount -> StartggConnect(account, openBrowser, onClose)
        is YoutubeAccount -> YoutubeConnect(account, openBrowser, onSignedIn, onClose)
        else -> LaunchedEffect(Unit) { onClose() }
    }
}

@Composable
private fun YoutubeConnect(account: YoutubeAccount, openBrowser: BrowserOpener, onSignedIn: () -> Unit, onClose: () -> Unit) {
    var state by remember { mutableStateOf<YoutubeSignInState>(YoutubeSignInState.Starting) }
    var attempt by remember { mutableStateOf(0) }

    // Leaving the dialog cancels this coroutine, which stops the local listener.
    LaunchedEffect(attempt) {
        state = YoutubeSignInState.Starting
        withContext(Dispatchers.IO) {
            YoutubeSignIn(account, SecureSignInSecrets, ::JdkLoopbackListener, openBrowser::open).run { state = it }
        }
        if (state is YoutubeSignInState.Connected) onSignedIn()
    }

    YoutubeConnectDialog(
        state = state,
        onOpenBrowser = openBrowser::open,
        onTryAgain = { attempt++ },
        onClose = onClose,
    )
}

@Composable
private fun StartggConnect(account: StartggAccount, openBrowser: BrowserOpener, onClose: () -> Unit) {
    var token by remember { mutableStateOf("") }
    var state by remember { mutableStateOf<StartggConnectState>(StartggConnectState.Entering()) }
    // Leaving the dialog cancels a running check.
    val scope = rememberCoroutineScope()

    StartggConnectDialog(
        state = state,
        token = token,
        onTokenChange = {
            token = it
            if (state is StartggConnectState.Entering) state = StartggConnectState.Entering()
        },
        onOpenTokenPage = openBrowser::open,
        onConnect = {
            state = StartggConnectState.Checking
            scope.launch { state = withContext(Dispatchers.IO) { account.connect(token) } }
        },
        onClose = onClose,
    )
}

@Composable
private fun TwitchConnect(account: TwitchAccount, openBrowser: BrowserOpener, onClose: () -> Unit) {
    var state by remember { mutableStateOf<TwitchSignInState>(TwitchSignInState.Starting) }
    var attempt by remember { mutableStateOf(0) }
    var openedForAttempt by remember { mutableStateOf(-1) }

    // Leaving the dialog cancels this coroutine, which stops polling.
    LaunchedEffect(attempt) {
        state = TwitchSignInState.Starting
        withContext(Dispatchers.IO) { TwitchSignIn(account).run { state = it } }
    }
    LaunchedEffect(state) {
        val current = state
        if (current is TwitchSignInState.WaitingForApproval && openedForAttempt != attempt) {
            openedForAttempt = attempt
            openBrowser.open(current.verificationUri)
        }
    }

    TwitchConnectDialog(
        state = state,
        onOpenBrowser = openBrowser::open,
        onTryAgain = { attempt++ },
        onClose = onClose,
    )
}
