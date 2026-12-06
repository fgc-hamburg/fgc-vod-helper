package de.fgchamburg.vodhelper.core.startgg

import de.fgchamburg.vodhelper.core.http.FakeHttpClient
import de.fgchamburg.vodhelper.core.http.HttpRequest
import de.fgchamburg.vodhelper.core.http.HttpResponse
import de.fgchamburg.vodhelper.core.http.NetworkException
import de.fgchamburg.vodhelper.core.project.MatchDetails
import de.fgchamburg.vodhelper.core.project.StartggEvent
import de.fgchamburg.vodhelper.core.project.StartggSet
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class StartggEventApiTest {
    private val slug = "tournament/fgc-hamburg-weekly-13/event/street-fighter-6"
    private val sf6 = MatchDetails(game = "Street Fighter 6")

    private fun event(videogame: String = SF6) = HttpResponse(
        200,
        """{"data":{"event":{"id":7,"name":"Street Fighter 6","tournament":{"name":"FGC Hamburg Weekly #13"},"videogame":$videogame}}}""",
    )

    private fun page(totalPages: Int?, vararg sets: String) = HttpResponse(
        200,
        """{"data":{"event":{"sets":{"pageInfo":{"totalPages":$totalPages},"nodes":[${sets.joinToString(",")}]}}}}""",
    )

    private fun set(id: String, round: String, p1: String, p2: String, games: String = "null") =
        "{\"id\":$id,\"fullRoundText\":\"$round\",\"slots\":[" +
            "{\"entrant\":{\"id\":11,\"name\":\"$p1\"}},{\"entrant\":{\"id\":12,\"name\":\"$p2\"}}],\"games\":$games}"

    /** A game: [picks] are (entrant id, character id). */
    private fun game(orderNum: Int, vararg picks: Pair<Int, Int>) =
        "{\"orderNum\":$orderNum,\"selections\":[" +
            picks.joinToString(",") { "{\"entrant\":{\"id\":${it.first}},\"selectionValue\":${it.second}}" } + "]}"

    private fun body(request: HttpRequest): JsonObject = Json.parseToJsonElement(request.body!!).jsonObject
    private fun isSets(request: HttpRequest) = body(request)["query"]!!.jsonPrimitive.content.startsWith("query EventSets")
    private fun pageOf(request: HttpRequest) = body(request)["variables"]!!.jsonObject["page"]!!.jsonPrimitive.int

    /** start.gg answering [event] for the event query and [sets] for each page of sets. */
    private fun fake(event: HttpResponse = event(), sets: (page: Int) -> HttpResponse) =
        FakeHttpClient { if (isSets(it)) sets(pageOf(it)) else event }

    private val twoPages = fake { page ->
        if (page == 1) {
            page(2, set("101", "Winners Final", "Alice", "Bob", "[${game(2, 12 to 2, 11 to 3)},${game(1, 11 to 1, 12 to 2)}]"))
        } else {
            page(2, set("\"preview_9_1_0\"", "Losers Round 1", "Carol", "Dave"))
        }
    }

    @Test
    fun `loads every page of sets with game round players and characters`() = runTest {
        assertEquals(
            EventResult.Loaded(
                StartggEvent(
                    url = "https://www.start.gg/tournament/fgc-hamburg-weekly-13/event/street-fighter-6",
                    name = "FGC Hamburg Weekly #13 – Street Fighter 6",
                    sets = listOf(
                        StartggSet("101", sf6.copy(round = "Winners Final", player1 = "Alice", player2 = "Bob", characters1 = "Ryu/Chun-Li", characters2 = "Ken")),
                        StartggSet("preview_9_1_0", sf6.copy(round = "Losers Round 1", player1 = "Carol", player2 = "Dave")),
                    ),
                    characters = listOf("Chun-Li", "Ken", "Ryu"),
                ),
            ),
            StartggApi(twoPages).event("tok", slug),
        )
    }

    @Test
    fun `requests use the slug the token and pages of 10`() = runTest {
        StartggApi(twoPages).event("tok", slug)

        val requests = twoPages.requests
        assertEquals(3, requests.size)
        requests.forEach { assertEquals("Bearer tok", it.headers.toMap()["Authorization"]) }
        assertEquals(buildJsonObject { put("slug", slug) }, body(requests[0])["variables"])
        assertEquals(
            listOf(1, 2).map { page -> buildJsonObject { put("slug", slug); put("page", page); put("perPage", 10) } },
            requests.drop(1).map { body(it)["variables"] },
        )
        val setsQuery = body(requests[1])["query"]!!.jsonPrimitive.content
        assertTrue("sortType: ROUND" in setsQuery)
        assertTrue("hideEmpty: true" in setsQuery)
    }

    @Test
    fun `the current user request has no variables`() = runTest {
        val http = FakeHttpClient { HttpResponse(200, """{"data":{"currentUser":{"id":42}}}""") }
        StartggApi(http).currentUser("tok")
        assertEquals(
            """{"query":"query CurrentUser { currentUser { id slug player { gamerTag } } }"}""",
            http.requests.single().body,
        )
    }

    @Test
    fun `a set seen on two pages is kept once`() = runTest {
        val http = fake { page ->
            if (page == 1) {
                page(2, set("101", "Winners Final", "Alice", "Bob"), set("102", "Winners Semi", "Carol", "Dave"))
            } else {
                page(2, set("102", "Losers Final", "Carol", "Dave"), set("103", "Grand Final", "Alice", "Carol"))
            }
        }
        val event = assertIs<EventResult.Loaded>(StartggApi(http).event("tok", slug)).event
        assertEquals(listOf("101", "102", "103"), event.sets.map { it.id })
        assertEquals("Winners Semi", event.sets[1].details.round)
    }

    @Test
    fun `unknown character ids are left out`() = runTest {
        val http = fake { page(1, set("101", "Winners Final", "Alice", "Bob", "[${game(1, 11 to 99, 12 to 2)},${game(2, 11 to 1, 12 to 98)}]")) }
        val details = assertIs<EventResult.Loaded>(StartggApi(http).event("tok", slug)).event.sets.single().details
        assertEquals("Ryu", details.characters1)
        assertEquals("Ken", details.characters2)
    }

    @Test
    fun `zero total pages stops after the first page`() = runTest {
        for (total in listOf(0, null)) {
            val http = fake { page(total, set("101", "Winners Final", "Alice", "Bob")) }
            val event = assertIs<EventResult.Loaded>(StartggApi(http).event("tok", slug)).event
            assertEquals(listOf("101"), event.sets.map { it.id })
            assertEquals(2, http.requests.size)
        }
    }

    @Test
    fun `display name falls back to the game name`() = runTest {
        val http = fake(event("""{"name":"SF6","displayName":"","characters":[]}""")) {
            page(1, set("101", "Winners Final", "Alice", "Bob"))
        }
        val event = assertIs<EventResult.Loaded>(StartggApi(http).event("tok", slug)).event
        assertEquals("SF6", event.sets.single().details.game)
    }

    @Test
    fun `the character list is distinct and sorted ignoring case`() = runTest {
        val http = fake(event("""{"name":"SF6","characters":[{"id":1,"name":"ryu"},{"id":2,"name":"Ken"},{"id":3,"name":"Ryu"},{"id":4,"name":"Ken"},{"id":5,"name":"akuma"}]}""")) {
            page(1, set("101", "Winners Final", "Alice", "Bob"))
        }
        val event = assertIs<EventResult.Loaded>(StartggApi(http).event("tok", slug)).event
        assertEquals(listOf("akuma", "Ken", "Ryu", "ryu"), event.characters)
    }

    @Test
    fun `missing event is not found`() = runTest {
        val http = fake(HttpResponse(200, """{"data":{"event":null}}""")) { error("no sets query expected") }
        assertEquals(EventResult.NotFound, StartggApi(http).event("tok", slug))
        assertEquals(1, http.requests.size)
    }

    @Test
    fun `rejected token is rejected`() = runTest {
        val http = FakeHttpClient { HttpResponse(400, """{"success":false,"message":"Invalid authentication token"}""") }
        assertEquals(EventResult.Rejected, StartggApi(http).event("tok", slug))
    }

    @Test
    fun `bad token characters are rejected without a request`() = runTest {
        val http = twoPages
        assertEquals(EventResult.Rejected, StartggApi(http).event("abc\u200Bdef", slug))
        assertEquals(EventResult.Rejected, StartggApi(http).event("", slug))
        assertEquals(0, http.requests.size)
    }

    @Test
    fun `unreachable is offline`() = runTest {
        val http = FakeHttpClient { throw NetworkException("Couldn't reach api.start.gg") }
        assertEquals(EventResult.Offline, StartggApi(http).event("tok", slug))
    }

    @Test
    fun `an answer without data fails instead of saying the event doesn't exist`() = runTest {
        val http = fake { HttpResponse(200, """{"success":false,"message":"Your query complexity is too high"}""") }
        assertEquals(EventResult.Failed("Your query complexity is too high"), StartggApi(http).event("tok", slug))
    }

    @Test
    fun `graphql errors fail with the first message`() = runTest {
        val http = fake { HttpResponse(200, """{"errors":[{"message":"Something broke"},{"message":"other"}],"data":null}""") }
        assertEquals(EventResult.Failed("Something broke"), StartggApi(http).event("tok", slug))
    }

    @Test
    fun `a rate limit waits a minute and tries again`() = runTest {
        var setsRequests = 0
        val http = fake {
            setsRequests++
            if (setsRequests == 1) RATE_LIMITED else page(1, set("101", "Winners Final", "Alice", "Bob"))
        }
        assertIs<EventResult.Loaded>(StartggApi(http).event("tok", slug))
        assertEquals(2, setsRequests)
        assertTrue(currentTime >= 60_000, "waited only ${currentTime}ms")
    }

    @Test
    fun `gives up after three rate limit waits`() = runTest {
        var setsRequests = 0
        val http = fake {
            setsRequests++
            RATE_LIMITED
        }
        val result = assertIs<EventResult.Failed>(StartggApi(http).event("tok", slug))
        assertTrue("Rate limit" in result.reason, result.reason)
        assertEquals(4, setsRequests)
    }

    private companion object {
        const val SF6 = """{"name":"Street Fighter 6","displayName":"Street Fighter 6","characters":""" +
            """[{"id":1,"name":"Ryu"},{"id":2,"name":"Ken"},{"id":3,"name":"Chun-Li"}]}"""
        val RATE_LIMITED = HttpResponse(429, """{"success":false,"message":"Rate limit exceeded - api-token"}""")
    }
}
