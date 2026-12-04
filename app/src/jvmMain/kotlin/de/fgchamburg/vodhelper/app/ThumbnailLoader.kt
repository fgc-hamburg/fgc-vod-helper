package de.fgchamburg.vodhelper.app

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.future.await
import org.jetbrains.skia.Image
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse.BodyHandlers
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException

/** Loads VOD thumbnails. Null when there is none or it can't be loaded; the screen then shows an empty box. */
fun interface ThumbnailLoader {
    suspend fun load(url: String): ImageBitmap?

    companion object {
        val None = ThumbnailLoader { null }
    }
}

/** Downloads thumbnails from Twitch and keeps them for the rest of the run. */
class HttpThumbnailLoader : ThumbnailLoader {
    private val client = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build()
    private val cache = ConcurrentHashMap<String, ImageBitmap>()

    // Thumbnails Twitch refused or that couldn't be read aren't asked for again this run.
    // Network failures are not remembered, so thumbnails appear once the connection is back.
    private val broken: MutableSet<String> = ConcurrentHashMap.newKeySet()

    override suspend fun load(url: String): ImageBitmap? {
        cache[url]?.let { return it }
        if (url in broken) return null
        return try {
            val request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20)).build()
            val response = client.sendAsync(request, BodyHandlers.ofByteArray()).await()
            if (response.statusCode() !in 200..299) {
                broken += url
                return null
            }
            val image = runCatching { Image.makeFromEncoded(response.body()).toComposeImageBitmap() }.getOrNull()
            if (image == null) broken += url else cache[url] = image
            image
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null // a missing thumbnail is not worth an error message
        }
    }
}
