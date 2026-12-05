package de.fgchamburg.vodhelper.core.player

import de.fgchamburg.vodhelper.core.project.DownloadState
import de.fgchamburg.vodhelper.core.project.MediaInfo
import de.fgchamburg.vodhelper.core.project.VideoSettings
import de.fgchamburg.vodhelper.core.project.Vod
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class TimelineTest {
    private fun timeline(vararg durations: Long, rate: FrameRate = FrameRate.DEFAULT) =
        Timeline(durations.mapIndexed { i, d -> TimelineVod("v$i", "vods/v$i.mp4", d, rate) })

    private val three = timeline(10_000, 4_000, 6_000)

    @Test
    fun `starts, boundaries and total`() {
        assertEquals(listOf(0L, 10_000L, 14_000L), three.starts)
        assertEquals(listOf(10_000L, 14_000L), three.boundaries)
        assertEquals(20_000, three.totalMillis)
    }

    @Test
    fun `boundaries are where each later vod starts`() {
        assertEquals(emptyList(), timeline(5_000).boundaries)
        assertEquals(listOf(10_000L, 14_000L), three.boundaries)
    }

    @Test
    fun `points in the timeline`() {
        assertEquals(TimelinePoint(0, 0), three.pointAt(0))
        assertEquals(TimelinePoint(0, 9_999), three.pointAt(9_999))
        assertEquals(TimelinePoint(1, 0), three.pointAt(10_000))
        assertEquals(TimelinePoint(1, 3_999), three.pointAt(13_999))
        assertEquals(TimelinePoint(2, 0), three.pointAt(14_000))
        assertEquals(TimelinePoint(2, 6_000), three.pointAt(20_000))
    }

    @Test
    fun `points outside the timeline are clamped`() {
        assertEquals(TimelinePoint(0, 0), three.pointAt(-5))
        assertEquals(TimelinePoint(2, 6_000), three.pointAt(25_000))
        assertEquals(0, three.clamp(-5))
        assertEquals(20_000, three.clamp(25_000))
        assertEquals(12_000, three.clamp(12_000))
    }

    @Test
    fun `global time of a point`() {
        assertEquals(10_500, three.globalOf(TimelinePoint(1, 500)))
        assertEquals(0, three.globalOf(TimelinePoint(0, 0)))
        assertEquals(20_000, three.globalOf(TimelinePoint(2, 6_000)))
        assertEquals(10_000, three.globalOf(TimelinePoint(1, -3)))
        assertEquals(14_000, three.globalOf(TimelinePoint(1, 9_000)))
    }

    @Test
    fun `needs at least one vod and positive lengths`() {
        assertFailsWith<IllegalArgumentException> { Timeline(emptyList()) }
        assertFailsWith<IllegalArgumentException> { timeline(1_000, 0) }
    }

    private val mixed = Timeline(
        listOf(
            TimelineVod("a", "vods/a.mp4", 10_000, FrameRate(60, 1)),
            TimelineVod("b", "vods/b.mp4", 4_000, FrameRate(30, 1)),
        ),
    )

    @Test
    fun `frame steps inside a vod`() {
        assertEquals(17, mixed.nextFrame(0))
        assertEquals(34, mixed.nextFrame(17))
        // At 16 frame 1 (starts 16.67) isn't on screen yet, so the next frame is still frame 1.
        assertEquals(17, mixed.nextFrame(16))
        assertEquals(17, mixed.previousFrame(34))
        assertEquals(0, mixed.previousFrame(17))
        assertEquals(10_034, mixed.nextFrame(10_000))
        assertEquals(10_067, mixed.nextFrame(10_034))
        assertEquals(10_000, mixed.previousFrame(10_034))
    }

    @Test
    fun `frame start at a time is the start of the frame on screen`() {
        assertEquals(0, mixed.frameStartAt(16))
        assertEquals(17, mixed.frameStartAt(17))
        assertEquals(17, mixed.frameStartAt(33))
        assertEquals(10_034, mixed.frameStartAt(10_066))
    }

    @Test
    fun `frame steps cross vod boundaries`() {
        // Last frame of VOD 0 is 599, starting at 9_983.33 (shown from 9_984); frame 600 would start at 10_000, the end of VOD 0.
        assertEquals(10_000, mixed.nextFrame(9_984))
        assertEquals(9_984, mixed.nextFrame(9_983))
        assertEquals(9_984, mixed.previousFrame(10_000))
    }

    @Test
    fun `frame steps stay put at the very start and end`() {
        assertEquals(0, mixed.previousFrame(0))
        assertEquals(14_000, mixed.nextFrame(14_000))
        // Last frame of VOD 1 is 119, starting at 3_966.67.
        assertEquals(13_967, mixed.previousFrame(14_000))
    }

    private fun vod(
        id: String,
        lengthMillis: Long = 60_000,
        download: DownloadState = DownloadState.DONE,
        localFile: String? = "vods/$id.mp4",
        media: MediaInfo? = null,
    ) = Vod(id, "Weekly $id", "2026-11-14T13:00:05Z", lengthMillis, localFile = localFile, download = download, media = media)

    private fun video(frameRate: String) = VideoSettings("h264", 1920, 1080, frameRate, "yuv420p")

    @Test
    fun `of builds the vods in project order from the downloaded files`() {
        val timeline = Timeline.of(
            listOf(
                vod("2", lengthMillis = 50_000, media = MediaInfo(49_500, video("30000/1001"))),
                vod("1", lengthMillis = 20_000),
            ),
        )!!
        assertEquals(
            listOf(
                TimelineVod("2", "vods/2.mp4", 49_500, FrameRate(30000, 1001)),
                TimelineVod("1", "vods/1.mp4", 20_000, FrameRate.DEFAULT),
            ),
            timeline.vods,
        )
    }

    @Test
    fun `of uses the default frame rate when the video's is missing or unusable`() {
        val timeline = Timeline.of(listOf(vod("1", media = MediaInfo(1_000)), vod("2", media = MediaInfo(1_000, video("0/0")))))!!
        assertEquals(listOf(FrameRate.DEFAULT, FrameRate.DEFAULT), timeline.vods.map { it.frameRate })
    }

    @Test
    fun `of is null until every vod is downloaded`() {
        assertNull(Timeline.of(emptyList()))
        assertNull(Timeline.of(listOf(vod("1"), vod("2", download = DownloadState.DOWNLOADING))))
        assertNull(Timeline.of(listOf(vod("1"), vod("2", localFile = null))))
    }

    @Test
    fun `of is null when a vod has no length`() {
        assertNull(Timeline.of(listOf(vod("1"), vod("2", lengthMillis = 0))))
    }
}
