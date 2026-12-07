package de.fgchamburg.vodhelper.core.project

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

const val PROJECT_SCHEMA_VERSION = 6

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
    /** The bundled tools used for the last export, in [de.fgchamburg.vodhelper.core.tools.VideoTool] order. */
    val toolVersions: List<ToolVersion> = emptyList(),
    /** The last finished export; null until one finishes. Added in schema 5. */
    val lastExport: ExportRecord? = null,
    /** An upload to YouTube that was started; null until one is. Added in schema 6. */
    val upload: UploadRecord? = null,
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

/** [characters]: the event game's character names, for autocomplete offline. Added in schema 4. */
@Serializable
data class StartggEvent(
    val url: String,
    val name: String,
    val sets: List<StartggSet> = emptyList(),
    val characters: List<String> = emptyList(),
)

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

/** One field of [MatchDetails]; the declaration order is the order fields are listed in. Added in schema 4. */
@Serializable
enum class MatchField {
    @SerialName("game") GAME,
    @SerialName("round") ROUND,
    @SerialName("player1") PLAYER1,
    @SerialName("characters1") CHARACTERS1,
    @SerialName("player2") PLAYER2,
    @SerialName("characters2") CHARACTERS2,
}

fun MatchDetails.get(field: MatchField): String = when (field) {
    MatchField.GAME -> game
    MatchField.ROUND -> round
    MatchField.PLAYER1 -> player1
    MatchField.CHARACTERS1 -> characters1
    MatchField.PLAYER2 -> player2
    MatchField.CHARACTERS2 -> characters2
}

fun MatchDetails.with(field: MatchField, value: String): MatchDetails = when (field) {
    MatchField.GAME -> copy(game = value)
    MatchField.ROUND -> copy(round = value)
    MatchField.PLAYER1 -> copy(player1 = value)
    MatchField.CHARACTERS1 -> copy(characters1 = value)
    MatchField.PLAYER2 -> copy(player2 = value)
    MatchField.CHARACTERS2 -> copy(characters2 = value)
}

/** A point in a VOD, in whole milliseconds so it round-trips exactly. */
@Serializable
data class VodPosition(val vodId: String, val millis: Long)

/** [edited]: the fields typed by hand, which a start.gg refresh keeps; distinct, in [MatchField] order. Added in schema 4. */
@Serializable
data class Match(
    val start: VodPosition,
    val end: VodPosition,
    val details: MatchDetails = MatchDetails(),
    val startggSetId: String? = null,
    val edited: List<MatchField> = emptyList(),
)

@Serializable
data class ToolVersion(val tool: String, val version: String)

/**
 * A finished export: [video] is the written file's absolute path, [lengthMillis] its checked length.
 * [reencodedVods]: VODs whose matches were re-encoded to match the others' settings, in project order.
 */
@Serializable
data class ExportRecord(val video: String, val lengthMillis: Long, val reencodedVods: List<String> = emptyList())

@Serializable
enum class Visibility {
    @SerialName("private") PRIVATE,
    @SerialName("unlisted") UNLISTED,
    @SerialName("public") PUBLIC,
}

/**
 * An upload of an exported [video] (absolute path) with its [description] file (absolute path) and [title].
 * [sessionUrl]: YouTube's resumable upload address once the upload started (not a sign-in token); [videoId] once YouTube has the whole video.
 */
@Serializable
data class UploadRecord(
    val video: String,
    val description: String,
    val title: String,
    val visibility: Visibility = Visibility.PRIVATE,
    val sessionUrl: String? = null,
    val videoId: String? = null,
)
