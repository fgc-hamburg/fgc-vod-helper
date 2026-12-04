package de.fgchamburg.vodhelper.core.youtube

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class JdkLoopbackListenerTest {
    private val browser = HttpClient.newHttpClient()

    private fun get(url: String): HttpResponse<String> =
        browser.send(HttpRequest.newBuilder(URI(url)).build(), HttpResponse.BodyHandlers.ofString())

    @Test
    fun `receives google's redirect and tells the browser it worked`() = runBlocking {
        JdkLoopbackListener().use { listener ->
            assertTrue(listener.redirectUri.matches(Regex("""http://127\.0\.0\.1:\d+""")))
            val page = async(Dispatchers.IO) { get("${listener.redirectUri}/?state=s%2F1&code=4%2F0Ab&scope=x") }

            val redirect = withTimeout(10_000) { listener.awaitRedirect() }
            assertEquals(Redirect("4/0Ab", "s/1", null), redirect)
            listener.respond(true)

            val response = withTimeout(10_000) { page.await() }
            assertEquals(200, response.statusCode())
            assertTrue(YoutubeMessages.BROWSER_DONE in response.body())
        }
    }

    @Test
    fun `other requests don't count as the redirect`() = runBlocking {
        JdkLoopbackListener().use { listener ->
            val favicon = withContext(Dispatchers.IO) { get("${listener.redirectUri}/favicon.ico") }
            assertEquals(404, favicon.statusCode())

            val page = async(Dispatchers.IO) { get("${listener.redirectUri}/?error=access_denied&state=s") }
            assertEquals(Redirect(null, "s", "access_denied"), withTimeout(10_000) { listener.awaitRedirect() })
            listener.respond(false)
            assertTrue(YoutubeMessages.BROWSER_FAILED in withTimeout(10_000) { page.await() }.body())
        }
    }
}
