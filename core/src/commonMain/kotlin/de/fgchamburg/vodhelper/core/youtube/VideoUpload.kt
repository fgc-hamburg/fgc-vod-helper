package de.fgchamburg.vodhelper.core.youtube

import de.fgchamburg.vodhelper.core.project.UploadRecord

data class UploadProgress(val sentBytes: Long, val totalBytes: Long) {
    val fraction: Double
        get() = if (totalBytes <= 0) 0.0 else (sentBytes.toDouble() / totalBytes).coerceIn(0.0, 1.0)
}

sealed interface UploadResult {
    data class Done(val videoId: String) : UploadResult

    /** [message] is ready to show; the upload can be resumed. [accessLost]: YouTube must be reconnected first. */
    data class Stopped(val message: String, val accessLost: Boolean = false) : UploadResult
}

/** Uploads an export to YouTube. Tests use a fake. Cancel the coroutine to pause; the session stays resumable. */
fun interface VideoUpload {
    /** [onSession] gets a new resumable session address and must have saved it before returning; no video byte is sent before. */
    suspend fun upload(
        record: UploadRecord,
        onSession: suspend (String) -> Unit,
        onProgress: (UploadProgress) -> Unit,
    ): UploadResult
}
