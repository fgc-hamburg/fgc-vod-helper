package de.fgchamburg.vodhelper.core.startgg

import de.fgchamburg.vodhelper.core.http.FakeHttpClient
import de.fgchamburg.vodhelper.core.http.HttpResponse
import de.fgchamburg.vodhelper.core.http.NetworkException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

class StartggApiTest {
    private fun user(player: String) = HttpResponse(
        200,
        """{"data":{"currentUser":{"id":42,"slug":"user/abc123","player":$player}},"extensions":{"cacheControl":{}}}""",
    )

    private suspend fun answer(response: HttpResponse) = StartggApi(FakeHttpClient { response }).currentUser("tok")

    @Test
    fun `asks for the current user with the token`() = runTest {
        val http = FakeHttpClient { user("""{"gamerTag":"Renato"}""") }
        StartggApi(http).currentUser("tok-123")

        val request = http.requests.single()
        assertEquals("POST", request.method)
        assertEquals("https://api.start.gg/gql/alpha", request.url)
        assertEquals(
            listOf("Content-Type" to "application/json", "Authorization" to "Bearer tok-123"),
            request.headers,
        )
        val query = Json.parseToJsonElement(request.body!!).jsonObject["query"]!!.jsonPrimitive.content
        assertEquals("query CurrentUser { currentUser { id slug player { gamerTag } } }", query)
    }

    @Test
    fun `found reads the gamer tag`() = runTest {
        assertEquals(UserResult.Found("42", "Renato"), answer(user("""{"gamerTag":"Renato"}""")))
    }

    @Test
    fun `without a gamer tag the slug is used`() = runTest {
        assertEquals(UserResult.Found("42", "user/abc123"), answer(user("null")))
        assertEquals(UserResult.Found("42", "user/abc123"), answer(user("""{"gamerTag":" "}""")))
    }

    @Test
    fun `invalid token answer is rejected`() = runTest {
        // What start.gg really answers for a wrong or expired token (checked 2026-12-04).
        val invalid = HttpResponse(
            400,
            """{"success":false,"fields":null,"message":"Invalid authentication token","errorId":"7d9604"}""",
        )
        assertEquals(UserResult.Rejected, answer(invalid))
        assertEquals(UserResult.Rejected, answer(HttpResponse(401, "")))
        assertEquals(UserResult.Rejected, answer(HttpResponse(403, """{"message":"Invalid authentication token"}""")))
    }

    @Test
    fun `a forbidden page that isn't about the token is not a rejection`() = runTest {
        // e.g. a venue network's filter page; flagging the token would make the user reconnect for nothing
        assertEquals(UserResult.Failed("HTTP 403"), answer(HttpResponse(403, "<html>Blocked</html>")))
    }

    @Test
    fun `a token with characters that can't be sent is rejected without asking start gg`() = runTest {
        val http = FakeHttpClient { user("""{"gamerTag":"Renato"}""") }
        val api = StartggApi(http)
        assertEquals(UserResult.Rejected, api.currentUser("abc\u200Bdef"))
        assertEquals(UserResult.Rejected, api.currentUser("abc\ndef"))
        assertEquals(UserResult.Rejected, api.currentUser("abc def"))
        assertEquals(UserResult.Rejected, api.currentUser(""))
        assertEquals(0, http.requests.size)
    }

    @Test
    fun `other bad requests fail with their message`() = runTest {
        assertEquals(
            UserResult.Failed("Query complexity too high"),
            answer(HttpResponse(400, """{"success":false,"message":"Query complexity too high"}""")),
        )
    }

    @Test
    fun `server errors and rate limits fail with the status`() = runTest {
        assertEquals(UserResult.Failed("HTTP 503"), answer(HttpResponse(503, "<html>down</html>")))
        assertEquals(
            UserResult.Failed("Rate limit exceeded - api-token"),
            answer(HttpResponse(429, """{"success":false,"message":"Rate limit exceeded - api-token"}""")),
        )
    }

    @Test
    fun `graphql errors fail with the first message`() = runTest {
        assertEquals(
            UserResult.Failed("Something broke"),
            answer(HttpResponse(200, """{"errors":[{"message":"Something broke"},{"message":"other"}],"data":null}""")),
        )
    }

    @Test
    fun `no user fails`() = runTest {
        assertEquals(
            UserResult.Failed("start.gg didn't return a user"),
            answer(HttpResponse(200, """{"data":{"currentUser":null}}""")),
        )
    }

    @Test
    fun `unreachable is offline`() = runTest {
        val api = StartggApi(FakeHttpClient { throw NetworkException("Couldn't reach api.start.gg") })
        assertEquals(UserResult.Offline, api.currentUser("tok"))
    }
}
