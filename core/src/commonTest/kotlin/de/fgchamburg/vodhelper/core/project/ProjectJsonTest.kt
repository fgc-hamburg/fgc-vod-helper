package de.fgchamburg.vodhelper.core.project

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ProjectJsonTest {
    private val details = MatchDetails("Street Fighter 6", "Winners Final", "Alice", "Bob", "Ryu", "Ken")

    private val sample = Project(
        name = "Hamburg Weekly #12",
        vods = listOf(
            Vod(
                "2301234567", "Weekly #12 pt 1", "2026-11-14T13:00:05Z", 7_200_000,
                "https://static-cdn.jtvnw.net/cf_vods/d1m7jfoe9zdc1j/abc/thumb/thumb0-320x180.jpg",
                "vods/2301234567.mp4", DownloadState.DONE,
                MediaInfo(
                    7_201_533,
                    VideoSettings("h264", 1920, 1080, "60/1", "yuv420p"),
                    AudioSettings("aac", 48000, 2),
                ),
            ),
            Vod("2301234568", "Weekly #12 pt 2", "2026-11-14T16:00:00Z", 3_600_000, download = DownloadState.PAUSED),
        ),
        startggEvent = StartggEvent(
            "https://www.start.gg/tournament/hh-weekly-12/event/sf6",
            "SF6 Singles",
            listOf(StartggSet("78901234", details)),
            listOf("Ken", "Ryu"),
        ),
        matches = listOf(
            Match(VodPosition("2301234567", 61_000), VodPosition("2301234567", 754_500), details, "78901234", listOf(MatchField.CHARACTERS2)),
        ),
        descriptionHeader = "Hamburg Weekly #12\nResults: start.gg",
        exportTitle = "Hamburg Weekly #12 – SF6",
        toolVersions = listOf(ToolVersion("ffmpeg", "8.1.2"), ToolVersion("yt-dlp", "2026.10.26")),
        lastExport = ExportRecord("/Users/fgc/Videos/Hamburg Weekly #12 – SF6.mp4", 693_500, listOf("2301234567")),
    )

    // Written by hand from the field order in the plan, not generated from the code.
    private val sampleGolden = """
{
    "schemaVersion": 6,
    "name": "Hamburg Weekly #12",
    "vods": [
        {
            "id": "2301234567",
            "title": "Weekly #12 pt 1",
            "broadcastStart": "2026-11-14T13:00:05Z",
            "lengthMillis": 7200000,
            "thumbnailUrl": "https://static-cdn.jtvnw.net/cf_vods/d1m7jfoe9zdc1j/abc/thumb/thumb0-320x180.jpg",
            "localFile": "vods/2301234567.mp4",
            "download": "done",
            "media": {
                "durationMillis": 7201533,
                "video": {
                    "codec": "h264",
                    "width": 1920,
                    "height": 1080,
                    "frameRate": "60/1",
                    "pixelFormat": "yuv420p"
                },
                "audio": {
                    "codec": "aac",
                    "sampleRate": 48000,
                    "channels": 2
                }
            }
        },
        {
            "id": "2301234568",
            "title": "Weekly #12 pt 2",
            "broadcastStart": "2026-11-14T16:00:00Z",
            "lengthMillis": 3600000,
            "thumbnailUrl": "",
            "localFile": null,
            "download": "paused",
            "media": null
        }
    ],
    "startggEvent": {
        "url": "https://www.start.gg/tournament/hh-weekly-12/event/sf6",
        "name": "SF6 Singles",
        "sets": [
            {
                "id": "78901234",
                "details": {
                    "game": "Street Fighter 6",
                    "round": "Winners Final",
                    "player1": "Alice",
                    "player2": "Bob",
                    "characters1": "Ryu",
                    "characters2": "Ken"
                }
            }
        ],
        "characters": [
            "Ken",
            "Ryu"
        ]
    },
    "matches": [
        {
            "start": {
                "vodId": "2301234567",
                "millis": 61000
            },
            "end": {
                "vodId": "2301234567",
                "millis": 754500
            },
            "details": {
                "game": "Street Fighter 6",
                "round": "Winners Final",
                "player1": "Alice",
                "player2": "Bob",
                "characters1": "Ryu",
                "characters2": "Ken"
            },
            "startggSetId": "78901234",
            "edited": [
                "characters2"
            ]
        }
    ],
    "descriptionHeader": "Hamburg Weekly #12\nResults: start.gg",
    "exportTitle": "Hamburg Weekly #12 – SF6",
    "toolVersions": [
        {
            "tool": "ffmpeg",
            "version": "8.1.2"
        },
        {
            "tool": "yt-dlp",
            "version": "2026.10.26"
        }
    ],
    "lastExport": {
        "video": "/Users/fgc/Videos/Hamburg Weekly #12 – SF6.mp4",
        "lengthMillis": 693500,
        "reencodedVods": [
            "2301234567"
        ]
    },
    "upload": null
}
""".trimStart()

    @Test
    fun `writes the exact expected text`() {
        assertEquals(sampleGolden, ProjectJson.encode(sample))
    }

    @Test
    fun `a new project writes every field`() {
        val expected = """
{
    "schemaVersion": 6,
    "name": "Hamburg Weekly #12",
    "vods": [],
    "startggEvent": null,
    "matches": [],
    "descriptionHeader": "",
    "exportTitle": "",
    "toolVersions": [],
    "lastExport": null,
    "upload": null
}
""".trimStart()
        assertEquals(expected, ProjectJson.encode(Project(name = "Hamburg Weekly #12")))
    }

    @Test
    fun `round trip`() {
        assertEquals(ProjectDecodeResult.Ok(sample), ProjectJson.decode(ProjectJson.encode(sample)))
    }

    @Test
    fun `same project gives the same text`() {
        val first = ProjectJson.encode(sample)
        assertEquals(first, ProjectJson.encode(sample))
        assertEquals(first, ProjectJson.encode(sample.copy()))
    }

    @Test
    fun `a newer schema version is refused`() {
        assertEquals(ProjectDecodeResult.TooNew, ProjectJson.decode("""{"schemaVersion": 7, "name": "x"}"""))
    }

    @Test
    fun `a version 1 file without thumbnails still loads`() {
        val v1 = """{"schemaVersion": 1, "name": "x", "vods": [{"id": "1", "title": "t", "broadcastStart": "2026-11-14T13:00:05Z", "lengthMillis": 5}]}"""
        val result = assertIs<ProjectDecodeResult.Ok>(ProjectJson.decode(v1))
        assertEquals(listOf(Vod("1", "t", "2026-11-14T13:00:05Z", 5)), result.project.vods)
        assertEquals("", result.project.vods.single().thumbnailUrl)
        // Saved again, it is a current-version file, so an older app says "update the app" instead of "damaged".
        assertEquals(PROJECT_SCHEMA_VERSION, result.project.schemaVersion)
        assertTrue(ProjectJson.encode(result.project).contains("\"schemaVersion\": 6,"))
    }

    @Test
    fun `a schema 2 file still loads`() {
        val v2 = """{"schemaVersion": 2, "name": "x", "vods": [{"id": "1", "title": "t", "broadcastStart": "2026-11-14T13:00:05Z", "lengthMillis": 5, "thumbnailUrl": "https://t/1.jpg", "localFile": "vods/1.mp4", "download": "done"}]}"""
        val result = assertIs<ProjectDecodeResult.Ok>(ProjectJson.decode(v2))
        assertEquals(
            listOf(Vod("1", "t", "2026-11-14T13:00:05Z", 5, "https://t/1.jpg", "vods/1.mp4", DownloadState.DONE, media = null)),
            result.project.vods,
        )
        assertEquals(PROJECT_SCHEMA_VERSION, result.project.schemaVersion)
        assertTrue(ProjectJson.encode(result.project).contains("\"schemaVersion\": 6,"))
    }

    @Test
    fun `a schema 4 file loads without a last export`() {
        val v4 = """{"schemaVersion": 4, "name": "x", "exportTitle": "t", "toolVersions": [{"tool": "ffmpeg", "version": "8.1.2"}]}"""
        val result = assertIs<ProjectDecodeResult.Ok>(ProjectJson.decode(v4))
        assertEquals(null, result.project.lastExport)
        assertEquals(listOf(ToolVersion("ffmpeg", "8.1.2")), result.project.toolVersions)
        assertEquals(PROJECT_SCHEMA_VERSION, result.project.schemaVersion)
    }

    @Test
    fun `a schema 5 file loads without an upload`() {
        val v5 = """{"schemaVersion": 5, "name": "x", "lastExport": {"video": "/v/x.mp4", "lengthMillis": 5}}"""
        val result = assertIs<ProjectDecodeResult.Ok>(ProjectJson.decode(v5))
        assertEquals(ExportRecord("/v/x.mp4", 5), result.project.lastExport)
        assertEquals(null, result.project.upload)
        assertEquals(PROJECT_SCHEMA_VERSION, result.project.schemaVersion)
        assertTrue(ProjectJson.encode(result.project).contains("\"schemaVersion\": 6,"))
    }

    @Test
    fun `an upload record round trips with every field`() {
        val project = Project(
            name = "x",
            upload = UploadRecord(
                video = "/v/Weekly.mp4",
                description = "/v/Weekly-description.txt",
                title = "Weekly",
                visibility = Visibility.UNLISTED,
                sessionUrl = "https://www.googleapis.com/upload/youtube/v3/videos?uploadType=resumable&upload_id=abc",
                videoId = "dQw4w9WgXcQ",
            ),
        )
        val text = ProjectJson.encode(project)
        assertTrue(text.contains("\"visibility\": \"unlisted\""))
        assertEquals(ProjectDecodeResult.Ok(project), ProjectJson.decode(text))
    }

    @Test
    fun `a schema 3 file loads with no typed fields and no character list`() {
        val v3 = """{"schemaVersion": 3, "name": "x", "startggEvent": {"url": "https://www.start.gg/tournament/t/event/e", "name": "E", "sets": [{"id": "1", "details": {"round": "Winners Final"}}]}, "matches": [{"start": {"vodId": "a", "millis": 0}, "end": {"vodId": "a", "millis": 5}, "startggSetId": "1"}]}"""
        val result = assertIs<ProjectDecodeResult.Ok>(ProjectJson.decode(v3))
        val event = assertNotNull(result.project.startggEvent)
        assertEquals(emptyList(), event.characters)
        assertEquals(listOf(StartggSet("1", MatchDetails(round = "Winners Final"))), event.sets)
        val match = result.project.matches.single()
        assertEquals(emptyList(), match.edited)
        assertEquals("1", match.startggSetId)
        assertEquals(PROJECT_SCHEMA_VERSION, result.project.schemaVersion)
    }

    @Test
    fun `missing schema version is unreadable`() {
        assertUnreadable(ProjectJson.decode("""{"name": "x"}"""))
    }

    @Test
    fun `broken json is unreadable`() {
        assertUnreadable(ProjectJson.decode("{not json"))
    }

    @Test
    fun `wrong types are unreadable`() {
        assertUnreadable(ProjectJson.decode("""{"schemaVersion": 1, "name": "x", "vods": "x"}"""))
    }

    @Test
    fun `unknown fields make the file unreadable instead of being dropped on the next save`() =
        assertUnreadable(ProjectJson.decode("""{"schemaVersion": 1, "name": "x", "future": 1}"""))

    private fun assertUnreadable(result: ProjectDecodeResult) {
        assertIs<ProjectDecodeResult.Unreadable>(result)
        assertTrue(result.reason.isNotBlank())
    }
}
