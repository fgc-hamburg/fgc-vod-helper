package de.fgchamburg.vodhelper.core.startgg

import de.fgchamburg.vodhelper.core.http.HttpClient
import de.fgchamburg.vodhelper.core.http.HttpRequest
import de.fgchamburg.vodhelper.core.http.HttpResponse
import de.fgchamburg.vodhelper.core.http.NetworkException
import de.fgchamburg.vodhelper.core.project.StartggEvent
import de.fgchamburg.vodhelper.core.project.StartggSet
import kotlinx.coroutines.delay
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

sealed interface UserResult {
    /** [name] is what the app shows: the gamer tag, or the profile slug when there is none. */
    data class Found(val id: String, val name: String) : UserResult

    /** start.gg doesn't accept the token (wrong, expired or deleted). */
    data object Rejected : UserResult
    data object Offline : UserResult
    data class Failed(val reason: String) : UserResult
}

sealed interface EventResult {
    data class Loaded(val event: StartggEvent) : EventResult

    /** start.gg has no event with this slug. */
    data object NotFound : EventResult

    /** start.gg doesn't accept the token (wrong, expired or deleted). */
    data object Rejected : EventResult
    data object Offline : EventResult
    data class Failed(val reason: String) : EventResult
}

/** start.gg's GraphQL API, used with a personal token the user creates in their developer settings. */
class StartggApi(private val http: HttpClient) {
    companion object {
        const val API_URL = "https://api.start.gg/gql/alpha"
        const val TOKEN_PAGE_URL = "https://www.start.gg/admin/profile/developer"
        const val CURRENT_USER_QUERY = "query CurrentUser { currentUser { id slug player { gamerTag } } }"
        const val EVENT_QUERY = "query Event(\$slug: String) { event(slug: \$slug) { id name tournament { name } " +
            "videogame { name displayName characters { id name } } } }"

        // Characters are read from selectionValue (a character id) to keep each set cheap:
        // start.gg refuses requests that would return more than 1000 objects.
        const val SETS_QUERY = "query EventSets(\$slug: String, \$page: Int, \$perPage: Int) { event(slug: \$slug) { " +
            "sets(page: \$page, perPage: \$perPage, sortType: ROUND, filters: { hideEmpty: true }) { " +
            "pageInfo { totalPages } nodes { id fullRoundText slots { entrant { id name } } " +
            "games { orderNum selections { entrant { id } selectionValue } } } } } }"
        const val SETS_PER_PAGE = 10

        // start.gg allows 80 requests a minute; a big event can hit that while paging.
        const val RATE_LIMIT_WAIT_MILLIS = 60_000L
        const val RATE_LIMIT_RETRIES = 3
    }

    /** Who the token belongs to. This is also the token check. */
    suspend fun currentUser(token: String): UserResult {
        if (!sendable(token)) return UserResult.Rejected
        val response = try {
            post(token, GraphQlRequest(CURRENT_USER_QUERY))
        } catch (_: NetworkException) {
            return UserResult.Offline
        }
        if (!response.isSuccess) {
            val error = httpError(response)
            return if (error.rejected) UserResult.Rejected else UserResult.Failed(error.reason)
        }
        val parsed = parse(response.body, CurrentUserResponse.serializer()) ?: return UserResult.Failed("unexpected answer")
        parsed.errors.firstOrNull()?.let { return UserResult.Failed(it.message) }
        val user = parsed.data?.currentUser ?: return UserResult.Failed("start.gg didn't return a user")
        val id = user.id.content
        val name = user.player?.gamerTag?.takeIf { it.isNotBlank() } ?: user.slug?.takeIf { it.isNotBlank() } ?: id
        return UserResult.Found(id, name)
    }

    /** The event at [slug] (`tournament/<t>/event/<e>`) with all its sets, in start.gg's round order. */
    suspend fun event(token: String, slug: String): EventResult {
        if (!sendable(token)) return EventResult.Rejected
        val event = when (val answer = eventQuery(token, EVENT_QUERY, buildJsonObject { put("slug", slug) })) {
            is EventAnswer.Done -> return answer.result
            is EventAnswer.Found -> answer.event ?: return EventResult.NotFound
        }
        val game = event.videogame.gameName()
        val characters = event.videogame.characterNames()
        val sets = mutableListOf<StartggSet>()
        val seen = mutableSetOf<String>()
        var page = 1
        while (true) {
            val variables = buildJsonObject {
                put("slug", slug)
                put("page", page)
                put("perPage", SETS_PER_PAGE)
            }
            val connection = when (val answer = eventQuery(token, SETS_QUERY, variables)) {
                is EventAnswer.Done -> return answer.result
                is EventAnswer.Found -> (answer.event ?: return EventResult.NotFound).sets
            }
            val nodes = connection?.nodes.orEmpty().filterNotNull()
            if (nodes.isEmpty()) break
            // Results can change while paging and move a set to another page: the first one is kept.
            for (node in nodes) {
                val set = node.toStartggSet(game, characters)
                if (seen.add(set.id)) sets += set
            }
            val totalPages = connection?.pageInfo?.totalPages?.takeIf { it > 0 } ?: 1
            if (page >= totalPages) break
            page++
        }
        val names = characters.values.distinct().sortedWith(String.CASE_INSENSITIVE_ORDER.then(naturalOrder()))
        return EventResult.Loaded(StartggEvent(StartggEventLink.url(slug), event.displayName(), sets, names))
    }

    private sealed interface EventAnswer {
        data class Found(val event: EventNode?) : EventAnswer
        data class Done(val result: EventResult) : EventAnswer
    }

    /** Sends one event query; a rate limit waits a minute and sends it again, up to [RATE_LIMIT_RETRIES] times. */
    private suspend fun eventQuery(token: String, query: String, variables: JsonObject): EventAnswer {
        val request = GraphQlRequest(query, variables)
        var waits = 0
        while (true) {
            val response = try {
                post(token, request)
            } catch (_: NetworkException) {
                return EventAnswer.Done(EventResult.Offline)
            }
            val error = httpError(response)
            if (response.status == 429 || error.message.contains("rate limit", ignoreCase = true)) {
                if (waits == RATE_LIMIT_RETRIES) return EventAnswer.Done(EventResult.Failed(error.reason))
                waits++
                delay(RATE_LIMIT_WAIT_MILLIS)
                continue
            }
            if (!response.isSuccess) {
                return EventAnswer.Done(if (error.rejected) EventResult.Rejected else EventResult.Failed(error.reason))
            }
            val parsed = parse(response.body, EventResponse.serializer())
                ?: return EventAnswer.Done(EventResult.Failed("unexpected answer"))
            parsed.errors.firstOrNull()?.let { return EventAnswer.Done(EventResult.Failed(it.message)) }
            // Only `data` with a null event means "no such event"; an answer without `data` is an error.
            val data = parsed.data ?: return EventAnswer.Done(EventResult.Failed(error.message.ifBlank { "unexpected answer" }))
            return EventAnswer.Found(data.event)
        }
    }

    // Tokens are plain ASCII. Anything else (a zero-width space or line break picked up while copying)
    // can't go in a header: the HTTP client would throw, with the token in its message.
    private fun sendable(token: String) = token.isNotEmpty() && token.all { it in '!'..'~' }

    /** Throws [NetworkException] when start.gg can't be reached. */
    private suspend fun post(token: String, request: GraphQlRequest): HttpResponse {
        val body = startggJson.encodeToString(GraphQlRequest.serializer(), request)
        val headers = listOf("Content-Type" to "application/json", "Authorization" to "Bearer $token")
        return http.send(HttpRequest("POST", API_URL, headers, body))
    }

    private class HttpError(val message: String, val status: Int) {
        // A wrong or expired token gets 400 "Invalid authentication token" (not 401). Other refusals, like a
        // 403 page from a network filter, must not count: a rejected token is flagged until the user reconnects.
        val rejected = status == 401 || (status in setOf(400, 403) && message.contains("authentication", ignoreCase = true))
        val reason = message.ifBlank { "HTTP $status" }
    }

    /** start.gg's own `message` in [response] (blank when there is none), for refusals and rate limits. */
    private fun httpError(response: HttpResponse): HttpError {
        val message = parse(response.body, StartggError.serializer())?.message ?: ""
        return HttpError(message, response.status)
    }

    private fun <T> parse(body: String, deserializer: DeserializationStrategy<T>): T? = try {
        startggJson.decodeFromString(deserializer, body)
    } catch (_: Exception) {
        null
    }
}
