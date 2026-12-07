package de.fgchamburg.vodhelper.core.youtube

import de.fgchamburg.vodhelper.core.http.FakeHttpClient
import de.fgchamburg.vodhelper.core.http.HttpRequest
import de.fgchamburg.vodhelper.core.http.HttpResponse
import de.fgchamburg.vodhelper.core.http.NetworkException
import de.fgchamburg.vodhelper.core.project.UploadRecord
import de.fgchamburg.vodhelper.core.project.Visibility
import de.fgchamburg.vodhelper.core.twitch.TokenResult
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class YoutubeVideoUploadTest {
    private val total = 600 * 1024
    private val chunk = 256 * 1024
    private val videoBytes = ByteArray(total) { (it % 251).toByte() }
    private val dir: Path = Files.createTempDirectory("upload-test")
    private val video: Path = dir.resolve("Weekly.mp4").also { it.writeBytes(videoBytes) }
    private val descriptionText = "Weekly #12 – chapters\n0:00 Start\n"
    private val description: Path = dir.resolve("Weekly-description.txt").also { it.writeText(descriptionText) }
    private val record = UploadRecord(video.toString(), description.toString(), "Weekly #12", Visibility.UNLISTED)

    /** A small YouTube: keeps the bytes of its current session and answers like the resumable upload API. */
    private inner class FakeYoutube(var received: ByteArray = ByteArray(0), val videoId: String = "vid1") {
        private var sessions = 0

        /** Answers a request before YouTube does, or null to let it through. */
        var intercept: (HttpRequest) -> HttpResponse? = { null }
        val http = FakeHttpClient { request -> intercept(request) ?: answer(request) }
        val requests: List<HttpRequest> get() = http.requests
        val puts: List<HttpRequest> get() = requests.filter { it.method == "PUT" }

        private fun answer(request: HttpRequest): HttpResponse = when (request.method) {
            "POST" -> {
                sessions++
                received = ByteArray(0)
                HttpResponse(200, "", mapOf("location" to listOf("https://upload.example/session$sessions")))
            }
            else -> {
                val bytes = request.bytes
                if (bytes != null) {
                    val first = request.header("Content-Range")!!.removePrefix("bytes ").substringBefore('-').toInt()
                    check(first <= received.size) { "a gap before byte $first" }
                    received = received.copyOf(first) + bytes
                }
                if (received.size == total) {
                    HttpResponse(200, """{"kind":"youtube#video","id":"$videoId"}""")
                } else {
                    val range = if (received.isEmpty()) emptyMap() else mapOf("range" to listOf("bytes=0-${received.size - 1}"))
                    HttpResponse(308, "", range)
                }
            }
        }
    }

    private val tokenCalls = mutableListOf<Boolean>()
    private var tokenAnswer: (Boolean) -> TokenResult = { force -> TokenResult.Token(if (force) "t2" else "t1") }
    private val sessions = mutableListOf<String>()
    private val progress = mutableListOf<UploadProgress>()

    private fun uploader(youtube: FakeYoutube, delays: List<Long> = listOf(1_000, 2_000, 4_000, 8_000, 16_000, 32_000, 60_000)) =
        YoutubeVideoUpload(
            youtube.http,
            tokens = { force -> tokenCalls += force; tokenAnswer(force) },
            chunkBytes = chunk,
            retryDelaysMillis = delays,
        )

    private suspend fun YoutubeVideoUpload.run(r: UploadRecord = record) =
        upload(r, onSession = { sessions += it }, onProgress = { progress += it })

    private fun HttpRequest.header(name: String): String? = headers.firstOrNull { it.first.equals(name, true) }?.second

    private fun contentRanges(requests: List<HttpRequest>) = requests.map { it.header("Content-Range") }

    private fun quotaBody(reason: String) =
        """{"error":{"code":403,"message":"Quota used up.","errors":[{"reason":"$reason"}]}}"""

    @Test
    fun `a new upload sends the title, description and visibility, then the video in chunks`() = runTest {
        val youtube = FakeYoutube()

        val result = uploader(youtube).run()

        assertEquals(UploadResult.Done("vid1"), result)
        val start = youtube.requests.first()
        assertEquals("POST", start.method)
        assertEquals(UploadProtocol.START_URL, start.url)
        assertEquals(
            listOf(
                "Authorization" to "Bearer t1",
                "Content-Type" to "application/json; charset=UTF-8",
                "X-Upload-Content-Length" to "614400",
                "X-Upload-Content-Type" to "video/mp4",
            ),
            start.headers,
        )
        assertEquals(UploadProtocol.metadataJson("Weekly #12", descriptionText, Visibility.UNLISTED), start.body)
        assertEquals(
            listOf("bytes 0-262143/614400", "bytes 262144-524287/614400", "bytes 524288-614399/614400"),
            contentRanges(youtube.puts),
        )
        youtube.puts.forEach {
            assertEquals("https://upload.example/session1", it.url)
            assertEquals("Bearer t1", it.header("Authorization"))
            assertEquals("video/mp4", it.header("Content-Type"))
        }
        assertContentEquals(videoBytes, youtube.puts.map { it.bytes!! }.reduce(ByteArray::plus))
        assertEquals(listOf("https://upload.example/session1"), sessions)
        assertEquals(UploadProgress(0, 614400), progress.first())
        assertEquals(UploadProgress(614400, 614400), progress.last())
    }

    @Test
    fun `the session address is saved before any video byte is sent`() = runTest {
        val events = mutableListOf<String>()
        val youtube = FakeYoutube()
        youtube.intercept = { request -> events += request.method; null }

        uploader(youtube).upload(record, onSession = { events += "saved $it" }, onProgress = {})

        assertEquals(listOf("POST", "saved https://upload.example/session1", "PUT"), events.take(3))
    }

    @Test
    fun `a lost connection asks youtube where it stopped and goes on`() = runTest {
        val youtube = FakeYoutube()
        var failed = false
        youtube.intercept = { request ->
            if (!failed && request.header("Content-Range") == "bytes 262144-524287/614400") {
                failed = true
                throw NetworkException("offline")
            }
            null
        }

        val result = uploader(youtube).run()

        assertEquals(UploadResult.Done("vid1"), result)
        assertEquals(
            listOf(
                "bytes 0-262143/614400",
                "bytes 262144-524287/614400",
                "bytes */614400",
                "bytes 262144-524287/614400",
                "bytes 524288-614399/614400",
            ),
            contentRanges(youtube.puts),
        )
        assertEquals(null, youtube.puts[2].bytes)
        assertContentEquals(videoBytes, youtube.received)
        assertEquals(1_000, testScheduler.currentTime)
    }

    @Test
    fun `a saved session resumes where youtube stopped`() = runTest {
        val youtube = FakeYoutube(received = videoBytes.copyOf(262144))

        val result = uploader(youtube).run(record.copy(sessionUrl = "https://upload.example/saved"))

        assertEquals(UploadResult.Done("vid1"), result)
        assertTrue(youtube.requests.none { it.method == "POST" })
        assertEquals(
            listOf("bytes */614400", "bytes 262144-524287/614400", "bytes 524288-614399/614400"),
            contentRanges(youtube.puts),
        )
        assertEquals("https://upload.example/saved", youtube.puts.first().url)
        assertContentEquals(videoBytes, youtube.received)
        assertEquals(emptyList(), sessions)
        assertEquals(UploadProgress(262144, 614400), progress.first())
    }

    @Test
    fun `an expired session starts again from the beginning`() = runTest {
        val youtube = FakeYoutube(received = videoBytes.copyOf(262144))
        youtube.intercept = { request -> if (request.url.endsWith("/saved")) HttpResponse(404, "Not Found") else null }

        val result = uploader(youtube).run(record.copy(sessionUrl = "https://upload.example/saved"))

        assertEquals(UploadResult.Done("vid1"), result)
        assertEquals(listOf("PUT", "POST", "PUT", "PUT", "PUT"), youtube.requests.map { it.method })
        assertEquals(listOf("https://upload.example/session1"), sessions)
        assertEquals("bytes 0-262143/614400", youtube.puts[1].header("Content-Range"))
        assertContentEquals(videoBytes, youtube.received)
    }

    @Test
    fun `a second expired session stops`() = runTest {
        val youtube = FakeYoutube()
        youtube.intercept = { request -> if (request.method == "PUT") HttpResponse(410, "Gone") else null }

        val result = uploader(youtube).run(record.copy(sessionUrl = "https://upload.example/saved"))

        assertEquals(UploadResult.Stopped(UploadMessages.refused("HTTP 410")), result)
        assertEquals(listOf("https://upload.example/session1"), sessions)
    }

    @Test
    fun `server errors are retried`() = runTest {
        val youtube = FakeYoutube()
        var failed = false
        youtube.intercept = { request ->
            if (!failed && request.bytes != null) {
                failed = true
                HttpResponse(503, "Service Unavailable")
            } else {
                null
            }
        }

        val result = uploader(youtube).run()

        assertEquals(UploadResult.Done("vid1"), result)
        assertEquals("bytes */614400", youtube.puts[1].header("Content-Range"))
        assertContentEquals(videoBytes, youtube.received)
        assertEquals(1_000, testScheduler.currentTime)
    }

    @Test
    fun `gives up after the retries and keeps the session`() = runTest {
        val youtube = FakeYoutube()
        youtube.intercept = { request -> if (request.method == "PUT") throw NetworkException("offline") else null }

        val result = uploader(youtube, delays = listOf(10, 20)).run()

        assertEquals(UploadResult.Stopped(UploadMessages.CONNECTION_LOST), result)
        assertEquals(30, testScheduler.currentTime)
        assertEquals(listOf("https://upload.example/session1"), sessions)
        assertEquals(
            listOf("bytes 0-262143/614400", "bytes */614400", "bytes */614400"),
            contentRanges(youtube.puts),
        )
    }

    @Test
    fun `quota exceeded stops with a clear message`() = runTest {
        val youtube = FakeYoutube()
        youtube.intercept = { request -> if (request.method == "POST") HttpResponse(403, quotaBody("quotaExceeded")) else null }

        assertEquals(UploadResult.Stopped(UploadMessages.QUOTA_EXCEEDED), uploader(youtube).run())
        assertEquals(emptyList(), youtube.puts)
        assertEquals(emptyList(), sessions)
    }

    @Test
    fun `the channel upload limit and other refusals say so`() = runTest {
        val limited = FakeYoutube().apply {
            intercept = { request -> if (request.method == "POST") HttpResponse(403, quotaBody("uploadLimitExceeded")) else null }
        }
        assertEquals(UploadResult.Stopped(UploadMessages.UPLOAD_LIMIT), uploader(limited).run())

        val refused = FakeYoutube().apply {
            intercept = { request -> if (request.method == "PUT") HttpResponse(400, quotaBody("badContent")) else null }
        }
        assertEquals(UploadResult.Stopped(UploadMessages.refused("Quota used up.")), uploader(refused).run())

        val silent = FakeYoutube().apply {
            intercept = { request -> if (request.method == "POST") HttpResponse(400, "") else null }
        }
        assertEquals(UploadResult.Stopped(UploadMessages.refused("HTTP 400")), uploader(silent).run())

        val noAddress = FakeYoutube().apply {
            intercept = { request -> if (request.method == "POST") HttpResponse(200, "") else null }
        }
        assertEquals(
            UploadResult.Stopped(UploadMessages.refused("YouTube sent no upload address.")),
            uploader(noAddress).run(),
        )
    }

    @Test
    fun `a refused token renews once`() = runTest {
        val youtube = FakeYoutube()
        youtube.intercept = { request ->
            if (request.bytes != null && request.header("Authorization") == "Bearer t1") HttpResponse(401, "") else null
        }
        tokenAnswer = { force -> TokenResult.Token(if (force || tokenCalls.contains(true)) "t2" else "t1") }

        val result = uploader(youtube).run()

        assertEquals(UploadResult.Done("vid1"), result)
        assertEquals(listOf(false, false, true, false, false), tokenCalls)
        assertEquals(listOf("Bearer t1", "Bearer t2", "Bearer t2", "Bearer t2"), youtube.puts.map { it.header("Authorization") })
        assertContentEquals(videoBytes, youtube.received)
    }

    @Test
    fun `lost access stops and says so`() = runTest {
        val lost = UploadResult.Stopped(UploadMessages.ACCESS_LOST, accessLost = true)

        val noAccess = FakeYoutube()
        tokenAnswer = { TokenResult.AccessLost }
        assertEquals(lost, uploader(noAccess).run())
        assertEquals(emptyList(), noAccess.requests)

        val notConnected = FakeYoutube()
        tokenAnswer = { TokenResult.NotConnected }
        assertEquals(lost, uploader(notConnected).run())
        assertEquals(emptyList(), notConnected.requests)

        val refusesTwice = FakeYoutube()
        refusesTwice.intercept = { request -> if (request.method == "PUT") HttpResponse(401, "") else null }
        tokenAnswer = { force -> TokenResult.Token(if (force) "t2" else "t1") }
        assertEquals(lost, uploader(refusesTwice).run())
        assertEquals(listOf("Bearer t1", "Bearer t2"), refusesTwice.puts.map { it.header("Authorization") })
    }

    @Test
    fun `an offline token renewal is a lost connection`() = runTest {
        val youtube = FakeYoutube()
        var offline = true
        tokenAnswer = { if (offline) TokenResult.Offline.also { offline = false } else TokenResult.Token("t1") }

        assertEquals(UploadResult.Done("vid1"), uploader(youtube).run())
        assertEquals(1_000, testScheduler.currentTime)
    }

    @Test
    fun `a missing video stops and says so`() = runTest {
        val youtube = FakeYoutube()

        val result = uploader(youtube).run(record.copy(video = dir.resolve("gone.mp4").toString()))

        assertEquals(UploadResult.Stopped(UploadMessages.VIDEO_MISSING), result)
        assertEquals(emptyList(), youtube.requests)
    }

    @Test
    fun `a finished session answers done`() = runTest {
        val youtube = FakeYoutube(received = videoBytes.copyOf(), videoId = "vid9")

        val result = uploader(youtube).run(record.copy(sessionUrl = "https://upload.example/saved"))

        assertEquals(UploadResult.Done("vid9"), result)
        assertEquals(listOf("bytes */614400"), contentRanges(youtube.requests))
        assertEquals(UploadProgress(614400, 614400), progress.last())
    }

    @Test
    fun `youtube still busy with every byte is asked again, never sent an empty chunk`() = runTest {
        val youtube = FakeYoutube(received = videoBytes.copyOf(), videoId = "vid7")
        var busy = 2
        youtube.intercept = { request ->
            if (request.bytes == null && busy > 0) {
                busy--
                HttpResponse(308, "", mapOf("range" to listOf("bytes=0-614399")))
            } else {
                null
            }
        }

        val result = uploader(youtube, delays = listOf(10, 20, 40)).run(record.copy(sessionUrl = "https://upload.example/saved"))

        assertEquals(UploadResult.Done("vid7"), result)
        assertEquals(List(3) { "bytes */614400" }, contentRanges(youtube.requests))
        assertEquals(30, testScheduler.currentTime)
    }

    @Test
    fun `a finished upload without a video id stops`() = runTest {
        val youtube = FakeYoutube()
        youtube.intercept = { request -> if (request.method == "PUT") HttpResponse(200, "{}") else null }

        assertEquals(
            UploadResult.Stopped(UploadMessages.refused("YouTube didn't say which video it made.")),
            uploader(youtube).run(),
        )
    }
}
