package de.fgchamburg.vodhelper.core.youtube

import kotlin.coroutines.cancellation.CancellationException

/** One YouTube sign-in attempt: opens Google sign-in, waits for the browser to come back, saves the account. */
class YoutubeSignIn(
    private val account: YoutubeAccount,
    private val secrets: SignInSecrets,
    private val openListener: () -> LoopbackListener,
    private val openBrowser: (String) -> Unit,
) {
    /** Runs one attempt, reporting each state. Cancel the coroutine to stop waiting; the listener is closed either way. */
    suspend fun run(onState: (YoutubeSignInState) -> Unit) {
        onState(YoutubeSignInState.Starting)
        val listener = try {
            openListener()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return onState(failed("couldn't start the sign-in (${e.message})"))
        }
        listener.use { run(it, onState) }
    }

    private suspend fun run(listener: LoopbackListener, onState: (YoutubeSignInState) -> Unit) {
        val verifier = secrets.codeVerifier()
        val state = secrets.state()
        val url = account.auth.consentUrl(listener.redirectUri, secrets.codeChallenge(verifier), state)
        onState(YoutubeSignInState.WaitingForBrowser(url))
        openBrowser(url)

        val redirect = listener.awaitRedirect()
        if (redirect.state != state) {
            listener.respond(false)
            return onState(failed("the answer from the browser didn't match this sign-in"))
        }
        val code = redirect.code
        if (redirect.error != null || code == null) {
            listener.respond(false)
            return onState(
                if (redirect.error == "access_denied") YoutubeSignInState.Failed(YoutubeMessages.DENIED)
                else failed(redirect.error ?: "Google sent no code"),
            )
        }
        val result = account.auth.exchange(code, verifier, listener.redirectUri)
        listener.respond(result is ExchangeResult.Connected)
        when (result) {
            is ExchangeResult.Connected -> {
                try {
                    account.save(result.credential)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    return onState(failed("couldn't save the sign-in: ${e.message}"))
                }
                onState(YoutubeSignInState.Connected(result.credential.accountName))
            }
            ExchangeResult.Offline -> onState(YoutubeSignInState.Failed(YoutubeMessages.OFFLINE))
            is ExchangeResult.Failed -> onState(failed(result.reason))
        }
    }

    private fun failed(reason: String) = YoutubeSignInState.Failed(YoutubeMessages.failed(reason))
}
