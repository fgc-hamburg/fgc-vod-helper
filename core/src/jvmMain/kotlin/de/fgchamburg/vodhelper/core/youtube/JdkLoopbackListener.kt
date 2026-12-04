package de.fgchamburg.vodhelper.core.youtube

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * [LoopbackListener] on the JDK's built-in web server, bound to 127.0.0.1 on a free port.
 * Only the first request with a `code`, `error` or `state` counts; others (like favicon.ico) get 404.
 */
class JdkLoopbackListener : LoopbackListener {
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
    private val redirect = CompletableDeferred<Redirect>()
    private val outcome = CompletableFuture<Boolean>()

    // A waiting browser tab must not hold up other requests (like favicon.ico), so each gets its own thread.
    private val executor = Executors.newCachedThreadPool { Thread(it, "youtube-sign-in").apply { isDaemon = true } }

    override val redirectUri = "http://127.0.0.1:${server.address.port}"

    init {
        server.executor = executor
        server.createContext("/") { exchange -> exchange.use { handle(it) } }
        server.start()
    }

    private fun handle(exchange: HttpExchange) {
        val query = parseQuery(exchange.requestURI.rawQuery)
        if (exchange.requestURI.path != "/" || query.keys.none { it in setOf("code", "error", "state") } ||
            !redirect.complete(Redirect(query["code"], query["state"], query["error"]))
        ) {
            exchange.sendResponseHeaders(404, -1)
            return
        }
        // The browser tab waits until the app knows whether the sign-in worked (or the listener closes).
        val success = runCatching { outcome.get(2, TimeUnit.MINUTES) }.getOrDefault(false)
        val body = page(success).encodeToByteArray()
        exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
        exchange.sendResponseHeaders(200, body.size.toLong())
        exchange.responseBody.write(body)
    }

    override suspend fun awaitRedirect(): Redirect = redirect.await()

    override fun respond(success: Boolean) {
        outcome.complete(success)
    }

    override fun close() {
        outcome.complete(false)
        // Gives the browser's answer a moment to go out.
        server.stop(1)
        executor.shutdown()
    }

    private fun page(success: Boolean): String {
        val (title, text) = if (success) {
            YoutubeMessages.BROWSER_DONE_TITLE to YoutubeMessages.BROWSER_DONE
        } else {
            "FGC VOD Helper" to YoutubeMessages.BROWSER_FAILED
        }
        return "<!doctype html><html><head><meta charset=\"utf-8\"><title>$title</title></head>" +
            "<body style=\"font-family:sans-serif;text-align:center;margin-top:4em\"><h1>$title</h1><p>$text</p></body></html>"
    }

    private fun parseQuery(raw: String?): Map<String, String> =
        raw.orEmpty().split('&').filter { it.isNotEmpty() }.associate { part ->
            val (k, v) = part.split('=', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
            URLDecoder.decode(k, Charsets.UTF_8) to URLDecoder.decode(v, Charsets.UTF_8)
        }
}
