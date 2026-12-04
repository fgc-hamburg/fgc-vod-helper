package de.fgchamburg.vodhelper.core.youtube

import de.fgchamburg.vodhelper.core.Clock
import de.fgchamburg.vodhelper.core.accounts.AccountCredential
import de.fgchamburg.vodhelper.core.http.HttpClient
import de.fgchamburg.vodhelper.core.http.HttpRequest
import de.fgchamburg.vodhelper.core.http.HttpResponse
import de.fgchamburg.vodhelper.core.http.NetworkException
import de.fgchamburg.vodhelper.core.http.formEncode
import de.fgchamburg.vodhelper.core.twitch.RefreshResult

sealed interface ExchangeResult {
    data class Connected(val credential: AccountCredential) : ExchangeResult
    data object Offline : ExchangeResult

    /** [reason] is ready to show after "Couldn't connect to YouTube: ". */
    data class Failed(val reason: String) : ExchangeResult
}

/**
 * Google sign-in for installed apps (loopback redirect + PKCE) and reading the YouTube channel.
 * All HTTP goes through [http]. The client secret of a desktop client ships with the app; Google doesn't treat it as secret.
 */
class YoutubeAuth(
    private val clientId: String,
    private val clientSecret: String,
    private val http: HttpClient,
    val clock: Clock,
) {
    companion object {
        const val SCOPES =
            "https://www.googleapis.com/auth/youtube.upload https://www.googleapis.com/auth/youtube.readonly"
        const val AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth"
        const val TOKEN_URL = "https://oauth2.googleapis.com/token"
        const val CHANNELS_URL = "https://www.googleapis.com/youtube/v3/channels?part=snippet&mine=true"
    }

    /** The Google sign-in page. `prompt=consent` makes Google send a refresh token on every sign-in, also on reconnect. */
    fun consentUrl(redirectUri: String, codeChallenge: String, state: String): String =
        AUTH_URL + "?" + formEncode(
            listOf(
                "client_id" to clientId,
                "redirect_uri" to redirectUri,
                "response_type" to "code",
                "scope" to SCOPES,
                "code_challenge" to codeChallenge,
                "code_challenge_method" to "S256",
                "state" to state,
                "access_type" to "offline",
                "prompt" to "consent",
            ),
        )

    /** Trades the code from the redirect for tokens, then reads the channel the user signed in with. */
    suspend fun exchange(code: String, codeVerifier: String, redirectUri: String): ExchangeResult {
        val response = try {
            http.send(
                HttpRequest.form(
                    TOKEN_URL,
                    listOf(
                        "code" to code,
                        "client_id" to clientId,
                        "client_secret" to clientSecret,
                        "redirect_uri" to redirectUri,
                        "grant_type" to "authorization_code",
                        "code_verifier" to codeVerifier,
                    ),
                ),
            )
        } catch (_: NetworkException) {
            return ExchangeResult.Offline
        }
        if (!response.isSuccess) return ExchangeResult.Failed(errorMessage(response))
        val token = parse<GoogleTokenResponse>(response.body)
        if (token?.refreshToken == null) return ExchangeResult.Failed("unexpected answer from Google")
        return readChannel(token.accessToken, token.refreshToken, token.expiresIn)
    }

    /** Renews the access token. Google keeps the refresh token unless it sends a new one. */
    suspend fun refresh(credential: AccountCredential): RefreshResult {
        val refreshToken = credential.refreshSecret ?: return RefreshResult.AccessLost
        val response = try {
            http.send(
                HttpRequest.form(
                    TOKEN_URL,
                    listOf(
                        "client_id" to clientId,
                        "client_secret" to clientSecret,
                        "grant_type" to "refresh_token",
                        "refresh_token" to refreshToken,
                    ),
                ),
            )
        } catch (_: NetworkException) {
            return RefreshResult.Offline
        }
        return when {
            response.isSuccess -> {
                val token = parse<GoogleTokenResponse>(response.body) ?: return RefreshResult.Offline
                RefreshResult.Refreshed(
                    credential.copy(
                        secret = token.accessToken,
                        refreshSecret = token.refreshToken ?: refreshToken,
                        expiresAtEpochSeconds = clock.nowEpochSeconds() + token.expiresIn,
                        needsReconnect = false,
                    ),
                )
            }
            // invalid_grant: revoked, password changed, or the weekly expiry of apps in Testing.
            response.status == 400 || response.status == 401 -> RefreshResult.AccessLost
            else -> RefreshResult.Offline
        }
    }

    private suspend fun readChannel(accessToken: String, refreshToken: String, expiresIn: Long): ExchangeResult {
        val response = try {
            http.send(HttpRequest.get(CHANNELS_URL, listOf("Authorization" to "Bearer $accessToken")))
        } catch (_: NetworkException) {
            return ExchangeResult.Offline
        }
        if (!response.isSuccess) return ExchangeResult.Failed("couldn't read the channel name (HTTP ${response.status})")
        val channel = parse<ChannelsResponse>(response.body)?.items?.firstOrNull()
            ?: return ExchangeResult.Failed(YoutubeMessages.NO_CHANNEL)
        return ExchangeResult.Connected(
            AccountCredential(
                accountName = channel.snippet.title,
                secret = accessToken,
                refreshSecret = refreshToken,
                accountId = channel.id,
                expiresAtEpochSeconds = clock.nowEpochSeconds() + expiresIn,
            ),
        )
    }

    private fun errorMessage(response: HttpResponse): String {
        val error = parse<GoogleError>(response.body)
        return error?.errorDescription?.takeIf { it.isNotBlank() }
            ?: error?.error?.takeIf { it.isNotBlank() }
            ?: "HTTP ${response.status}"
    }

    private inline fun <reified T> parse(body: String): T? =
        try {
            youtubeJson.decodeFromString<T>(body)
        } catch (_: kotlinx.serialization.SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
}
