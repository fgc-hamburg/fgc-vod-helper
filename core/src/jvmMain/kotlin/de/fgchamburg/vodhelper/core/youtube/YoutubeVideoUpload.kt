package de.fgchamburg.vodhelper.core.youtube

import de.fgchamburg.vodhelper.core.http.HttpClient
import de.fgchamburg.vodhelper.core.http.HttpRequest
import de.fgchamburg.vodhelper.core.http.HttpResponse
import de.fgchamburg.vodhelper.core.http.NetworkException
import de.fgchamburg.vodhelper.core.project.UploadRecord
import de.fgchamburg.vodhelper.core.twitch.TokenResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardOpenOption

/**
 * Uploads through YouTube's resumable `videos.insert`: starts a session (or asks a saved one where it stopped),
 * then sends the video in chunks. Lost connections and server errors wait and resume; an expired session starts
 * again once. Cancel the coroutine to pause.
 */
class YoutubeVideoUpload(
    private val http: HttpClient,
    /** A valid access token; true forces a renewal (after a 401). */
    private val tokens: suspend (forceRefresh: Boolean) -> TokenResult,
    private val chunkBytes: Int = UploadProtocol.CHUNK_BYTES,
    private val retryDelaysMillis: List<Long> = listOf(1_000, 2_000, 4_000, 8_000, 16_000, 32_000, 60_000),
) : VideoUpload {
    override suspend fun upload(
        record: UploadRecord,
        onSession: suspend (String) -> Unit,
        onProgress: (UploadProgress) -> Unit,
    ): UploadResult {
        val video = Path.of(record.video)
        val total = withContext(Dispatchers.IO) { if (Files.isRegularFile(video)) Files.size(video) else null }
            ?: return UploadResult.Stopped(UploadMessages.VIDEO_MISSING)
        return Run(record, video, total, onSession, onProgress).go()
    }

    /** What YouTube's last answer means for the upload. */
    private sealed interface Step {
        /** YouTube has the first [bytes] bytes. */
        data class At(val bytes: Long) : Step
        data class Finished(val body: String) : Step
        data object Lost : Step
        data class Expired(val status: Int) : Step
        data class Stop(val result: UploadResult) : Step
    }

    private sealed interface Sent {
        data class Answer(val response: HttpResponse) : Sent
        data class Failed(val step: Step) : Sent
    }

    /** One `upload` call: the session address, retries and whether the session was already started again. */
    private inner class Run(
        private val record: UploadRecord,
        private val video: Path,
        private val total: Long,
        private val onSession: suspend (String) -> Unit,
        private val onProgress: (UploadProgress) -> Unit,
    ) {
        private var session = record.sessionUrl
        private var confirmed = 0L
        private var attempt = 0
        private var restarted = false

        suspend fun go(): UploadResult {
            var step = resume()
            while (true) {
                step = when (step) {
                    is Step.At -> {
                        if (step.bytes > confirmed) attempt = 0
                        confirmed = step.bytes
                        onProgress(UploadProgress(step.bytes, total))
                        // YouTube has every byte but hasn't finished: wait and ask again, within the same retries.
                        if (step.bytes >= total) Step.Lost else sendChunk(step.bytes)
                    }
                    is Step.Finished -> return finish(step.body)
                    Step.Lost -> {
                        if (attempt == retryDelaysMillis.size) return UploadResult.Stopped(UploadMessages.CONNECTION_LOST)
                        delay(retryDelaysMillis[attempt++])
                        resume()
                    }
                    is Step.Expired -> {
                        if (restarted) return UploadResult.Stopped(UploadMessages.refused("HTTP ${step.status}"))
                        restarted = true
                        startSession()
                    }
                    is Step.Stop -> return step.result
                }
            }
        }

        private suspend fun resume(): Step = if (session == null) startSession() else queryStatus(session!!)

        private suspend fun startSession(): Step {
            val description = readDescription() ?: return Step.Stop(UploadResult.Stopped(UploadMessages.VIDEO_MISSING))
            val body = UploadProtocol.metadataJson(record.title, description, record.visibility)
            val response = when (val sent = send { token ->
                HttpRequest(
                    "POST", UploadProtocol.START_URL,
                    listOf(
                        "Authorization" to "Bearer $token",
                        "Content-Type" to "application/json; charset=UTF-8",
                        "X-Upload-Content-Length" to total.toString(),
                        "X-Upload-Content-Type" to "video/mp4",
                    ),
                    body,
                )
            }) {
                is Sent.Failed -> return sent.step
                is Sent.Answer -> sent.response
            }
            if (!response.isSuccess) return refusal(response)
            val location = response.header("Location")
                ?: return Step.Stop(UploadResult.Stopped(UploadMessages.refused("YouTube sent no upload address.")))
            onSession(location)
            session = location
            confirmed = 0
            return Step.At(0)
        }

        private suspend fun queryStatus(session: String): Step = sessionAnswer(
            send { token ->
                HttpRequest(
                    "PUT", session,
                    listOf("Authorization" to "Bearer $token", "Content-Range" to UploadProtocol.statusRange(total)),
                )
            },
        )

        private suspend fun sendChunk(offset: Long): Step {
            val end = minOf(offset + chunkBytes, total)
            val chunk = readChunk(offset, (end - offset).toInt())
                ?: return Step.Stop(UploadResult.Stopped(UploadMessages.VIDEO_MISSING))
            val session = session!!
            return sessionAnswer(
                send { token ->
                    HttpRequest(
                        "PUT", session,
                        listOf(
                            "Authorization" to "Bearer $token",
                            "Content-Type" to "video/mp4",
                            "Content-Range" to UploadProtocol.contentRange(offset, end - 1, total),
                        ),
                        bytes = chunk,
                    )
                },
            )
        }

        private fun sessionAnswer(sent: Sent): Step {
            val response = when (sent) {
                is Sent.Failed -> return sent.step
                is Sent.Answer -> sent.response
            }
            return when (response.status) {
                308 -> Step.At(UploadProtocol.receivedBytes(response.header("Range")))
                200, 201 -> Step.Finished(response.body)
                404, 410 -> Step.Expired(response.status)
                else -> refusal(response)
            }
        }

        private fun finish(body: String): UploadResult {
            val id = UploadProtocol.videoId(body)
                ?: return UploadResult.Stopped(UploadMessages.refused("YouTube didn't say which video it made."))
            onProgress(UploadProgress(total, total))
            return UploadResult.Done(id)
        }

        private suspend fun readDescription(): String? = withContext(Dispatchers.IO) {
            try {
                Files.readString(Path.of(record.description), Charsets.UTF_8)
            } catch (_: NoSuchFileException) {
                null
            }
        }

        /** Bytes `[offset, offset + size)` of the video; null when the file is gone or got shorter. */
        private suspend fun readChunk(offset: Long, size: Int): ByteArray? = withContext(Dispatchers.IO) {
            try {
                FileChannel.open(video, StandardOpenOption.READ).use { channel ->
                    val buffer = ByteBuffer.allocate(size)
                    while (buffer.hasRemaining()) {
                        if (channel.read(buffer, offset + buffer.position()) < 0) return@withContext null
                    }
                    buffer.array()
                }
            } catch (_: NoSuchFileException) {
                null
            }
        }
    }

    /** Sends with a fresh token; renews it once after a 401. Lost connections and server errors become [Step.Lost]. */
    private suspend fun send(request: (token: String) -> HttpRequest): Sent {
        var renewed = false
        while (true) {
            val token = when (val t = tokens(renewed)) {
                is TokenResult.Token -> t.value
                TokenResult.Offline -> return Sent.Failed(Step.Lost)
                TokenResult.AccessLost, TokenResult.NotConnected -> return Sent.Failed(accessLost())
            }
            val response = try {
                http.send(request(token))
            } catch (_: NetworkException) {
                return Sent.Failed(Step.Lost)
            }
            when {
                response.status == 401 && renewed -> return Sent.Failed(accessLost())
                response.status == 401 -> renewed = true
                response.status in SERVER_ERRORS -> return Sent.Failed(Step.Lost)
                else -> return Sent.Answer(response)
            }
        }
    }

    private fun accessLost() = Step.Stop(UploadResult.Stopped(UploadMessages.ACCESS_LOST, accessLost = true))

    private fun refusal(response: HttpResponse): Step {
        val message = when (UploadProtocol.errorReason(response.body).takeIf { response.status == 403 }) {
            "quotaExceeded" -> UploadMessages.QUOTA_EXCEEDED
            "uploadLimitExceeded" -> UploadMessages.UPLOAD_LIMIT
            else -> UploadMessages.refused(UploadProtocol.errorMessage(response.body) ?: "HTTP ${response.status}")
        }
        return Step.Stop(UploadResult.Stopped(message))
    }

    private companion object {
        val SERVER_ERRORS = setOf(500, 502, 503, 504)
    }
}
