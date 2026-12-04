package de.fgchamburg.vodhelper.core.startgg

import de.fgchamburg.vodhelper.core.http.HttpClient
import de.fgchamburg.vodhelper.core.http.HttpRequest
import de.fgchamburg.vodhelper.core.http.HttpResponse
import de.fgchamburg.vodhelper.core.http.NetworkException

sealed interface UserResult {
    /** [name] is what the app shows: the gamer tag, or the profile slug when there is none. */
    data class Found(val id: String, val name: String) : UserResult

    /** start.gg doesn't accept the token (wrong, expired or deleted). */
    data object Rejected : UserResult
    data object Offline : UserResult
    data class Failed(val reason: String) : UserResult
}

/** start.gg's GraphQL API, used with a personal token the user creates in their developer settings. */
class StartggApi(private val http: HttpClient) {
    companion object {
        const val API_URL = "https://api.start.gg/gql/alpha"
        const val TOKEN_PAGE_URL = "https://www.start.gg/admin/profile/developer"
        const val CURRENT_USER_QUERY = "query CurrentUser { currentUser { id slug player { gamerTag } } }"
    }

    /** Who the token belongs to. This is also the token check. */
    suspend fun currentUser(token: String): UserResult {
        // Tokens are plain ASCII. Anything else (a zero-width space or line break picked up while copying)
        // can't go in a header: the HTTP client would throw, with the token in its message.
        if (token.isEmpty() || token.any { it !in '!'..'~' }) return UserResult.Rejected
        val body = startggJson.encodeToString(GraphQlRequest.serializer(), GraphQlRequest(CURRENT_USER_QUERY))
        val headers = listOf("Content-Type" to "application/json", "Authorization" to "Bearer $token")
        val response = try {
            http.send(HttpRequest("POST", API_URL, headers, body))
        } catch (_: NetworkException) {
            return UserResult.Offline
        }
        if (!response.isSuccess) return errorResult(response)
        val parsed = parse(response.body) ?: return UserResult.Failed("unexpected answer")
        parsed.errors.firstOrNull()?.let { return UserResult.Failed(it.message) }
        val user = parsed.data?.currentUser ?: return UserResult.Failed("start.gg didn't return a user")
        val id = user.id.content
        val name = user.player?.gamerTag?.takeIf { it.isNotBlank() } ?: user.slug?.takeIf { it.isNotBlank() } ?: id
        return UserResult.Found(id, name)
    }

    // A wrong or expired token gets 400 "Invalid authentication token" (not 401). Other refusals, like a
    // 403 page from a network filter, must not count: a rejected token is flagged until the user reconnects.
    private fun errorResult(response: HttpResponse): UserResult {
        val message = try {
            startggJson.decodeFromString(StartggError.serializer(), response.body).message
        } catch (_: Exception) {
            ""
        }
        val rejected = response.status == 401 ||
            (response.status in setOf(400, 403) && message.contains("authentication", ignoreCase = true))
        return when {
            rejected -> UserResult.Rejected
            message.isNotBlank() -> UserResult.Failed(message)
            else -> UserResult.Failed("HTTP ${response.status}")
        }
    }

    private fun parse(body: String): CurrentUserResponse? = try {
        startggJson.decodeFromString(CurrentUserResponse.serializer(), body)
    } catch (_: Exception) {
        null
    }
}
