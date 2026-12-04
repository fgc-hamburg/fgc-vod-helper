package de.fgchamburg.vodhelper.core.tools

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** yt-dlp's published releases. Tests use a fake. */
interface YtDlpReleases {
    /** The newest release's name, e.g. "2026.11.23". Throws IOException when it can't be read. */
    fun latestVersion(): String

    /** Saves the file [asset] of release [version] to [target]. Throws IOException on failure. */
    fun download(version: String, asset: String, target: Path)
}

/** Reads yt-dlp's releases on GitHub. */
class GitHubYtDlpReleases(
    private val http: HttpClient = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NORMAL)
        .connectTimeout(Duration.ofSeconds(30))
        .build(),
) : YtDlpReleases {
    override fun latestVersion(): String {
        val request = request(LATEST_URL, Duration.ofSeconds(30)).header("Accept", "application/vnd.github+json").build()
        val response = http.send(request, HttpResponse.BodyHandlers.ofString())
        checkOk(response.statusCode())
        return runCatching { Json.parseToJsonElement(response.body()).jsonObject["tag_name"]?.jsonPrimitive?.content }
            .getOrNull() ?: throw IOException("GitHub's answer had no release name")
    }

    override fun download(version: String, asset: String, target: Path) {
        val request = request("$DOWNLOAD_URL/$version/$asset", Duration.ofMinutes(1)).build()
        // The request timeout only covers the answer's start, so the whole file gets its own limit:
        // a connection that stalls halfway must not leave "Check for update" waiting forever.
        val future = http.sendAsync(request, HttpResponse.BodyHandlers.ofFile(target))
        val response = try {
            future.get(10, TimeUnit.MINUTES)
        } catch (e: TimeoutException) {
            future.cancel(true)
            throw IOException("the download took longer than 10 minutes")
        } catch (e: ExecutionException) {
            throw e.cause as? IOException ?: IOException(e.cause?.message ?: "download failed")
        }
        if (response.statusCode() != 200) Files.deleteIfExists(target)
        checkOk(response.statusCode())
    }

    private fun request(url: String, timeout: Duration) =
        HttpRequest.newBuilder(URI(url)).timeout(timeout).header("User-Agent", "FGC-VOD-Helper")

    private fun checkOk(status: Int) {
        if (status != 200) throw IOException("GitHub answered with error $status")
    }

    private companion object {
        const val LATEST_URL = "https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest"
        const val DOWNLOAD_URL = "https://github.com/yt-dlp/yt-dlp/releases/download"
    }
}
