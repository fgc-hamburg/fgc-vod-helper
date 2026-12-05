package de.fgchamburg.vodhelper.core.project

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

const val PROJECT_SCHEMA_VERSION = 3

/** Everything kept in a project's project.json. Property order is the order written to the file. */
@Serializable
data class Project(
    val schemaVersion: Int = PROJECT_SCHEMA_VERSION,
    val name: String,
    val vods: List<Vod> = emptyList(),
    val startggEvent: StartggEvent? = null,
    val matches: List<Match> = emptyList(),
    val descriptionHeader: String = "",
    val exportTitle: String = "",
    val toolVersions: List<ToolVersion> = emptyList(),
)

@Serializable
data class Vod(
    /** Twitch video ID. */
    val id: String,
    val title: String,
    /** ISO-8601 UTC as Twitch gives it, e.g. "2026-11-14T13:00:05Z". */
    val broadcastStart: String,
    val lengthMillis: Long,
    /** Twitch's thumbnail at 320×180; "" when Twitch has none yet. Added in schema 2. */
    val thumbnailUrl: String = "",
    /** Relative to the project folder, "/" separators. */
    val localFile: String? = null,
    val download: DownloadState = DownloadState.NOT_STARTED,
    /** Read from the downloaded file by ffprobe; null until the download is done. Added in schema 3. */
    val media: MediaInfo? = null,
)

/** [DOWNLOADING]: the user wants it downloaded and it isn't finished (running, waiting its turn, or interrupted by a closed app). */
@Serializable
enum class DownloadState {
    @SerialName("not-started") NOT_STARTED,
    @SerialName("downloading") DOWNLOADING,
    @SerialName("paused") PAUSED,
    @SerialName("done") DONE,
    @SerialName("failed") FAILED,
    @SerialName("expired") EXPIRED,
}

@Serializable
data class MediaInfo(val durationMillis: Long, val video: VideoSettings? = null, val audio: AudioSettings? = null)

/** [frameRate] exactly as ffprobe gives it, e.g. "60/1" or "30000/1001". */
@Serializable
data class VideoSettings(val codec: String, val width: Int, val height: Int, val frameRate: String, val pixelFormat: String)

@Serializable
data class AudioSettings(val codec: String, val sampleRate: Int, val channels: Int)

@Serializable
data class StartggEvent(val url: String, val name: String, val sets: List<StartggSet> = emptyList())

@Serializable
data class StartggSet(val id: String, val details: MatchDetails)

@Serializable
data class MatchDetails(
    val game: String = "",
    val round: String = "",
    val player1: String = "",
    val player2: String = "",
    val characters1: String = "",
    val characters2: String = "",
)

/** A point in a VOD, in whole milliseconds so it round-trips exactly. */
@Serializable
data class VodPosition(val vodId: String, val millis: Long)

@Serializable
data class Match(
    val start: VodPosition,
    val end: VodPosition,
    val details: MatchDetails = MatchDetails(),
    val startggSetId: String? = null,
)

@Serializable
data class ToolVersion(val tool: String, val version: String)
