package de.fgchamburg.vodhelper.core.youtube

/** What the browser brought back to the app: the query of Google's redirect. */
data class Redirect(val code: String?, val state: String?, val error: String?) {
    // the code is a secret until exchanged
    override fun toString() = "Redirect(state=$state, error=$error, code=${if (code == null) "null" else "***"})"
}

/** A one-shot local web address that receives Google's redirect after sign-in. */
interface LoopbackListener : AutoCloseable {
    /** e.g. `http://127.0.0.1:53124`; Google redirects here. */
    val redirectUri: String

    /** Waits for the browser to come back. Cancel the coroutine to stop waiting. */
    suspend fun awaitRedirect(): Redirect

    /** Tells the browser how it went, then stops listening. */
    fun respond(success: Boolean)

    override fun close()
}

/** PKCE (RFC 7636) and the anti-forgery state value, generated fresh for each sign-in. */
interface SignInSecrets {
    fun codeVerifier(): String
    fun codeChallenge(verifier: String): String
    fun state(): String
}
