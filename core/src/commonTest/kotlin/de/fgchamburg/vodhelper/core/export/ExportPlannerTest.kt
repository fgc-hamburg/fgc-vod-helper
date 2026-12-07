package de.fgchamburg.vodhelper.core.export

import de.fgchamburg.vodhelper.core.description.DescriptionBuilder
import de.fgchamburg.vodhelper.core.marking.MarkMessages
import de.fgchamburg.vodhelper.core.project.AudioSettings
import de.fgchamburg.vodhelper.core.project.DownloadState
import de.fgchamburg.vodhelper.core.project.Match
import de.fgchamburg.vodhelper.core.project.MediaInfo
import de.fgchamburg.vodhelper.core.project.Project
import de.fgchamburg.vodhelper.core.project.VideoSettings
import de.fgchamburg.vodhelper.core.project.Vod
import de.fgchamburg.vodhelper.core.project.VodPosition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class ExportPlannerTest {
    private val hd = VideoSettings("h264", 1920, 1080, "60/1", "yuv420p")
    private val sd = VideoSettings("h264", 1280, 720, "30/1", "yuv420p")
    private val stereo = AudioSettings("aac", 48000, 2)
    private val mono = AudioSettings("aac", 44100, 1)

    private fun vod(id: String, seconds: Long, video: VideoSettings = hd, audio: AudioSettings = stereo) = Vod(
        id, "VOD $id", "2026-11-14T13:00:05Z", seconds * 1000, localFile = "vods/$id.mp4", download = DownloadState.DONE,
        media = MediaInfo(seconds * 1000, video, audio),
    )

    private fun match(vod: String, start: Long, end: Long) = Match(VodPosition(vod, start), VodPosition(vod, end))

    // Keyframes every 2 s, 21 ms after the whole second as in a Twitch download (video starts after the audio).
    private val keyframes = (0 until 3600L step 2).map { it * 1_000_000 + 21_333 }

    private fun plan(project: Project, lists: Map<String, List<Long>?> = project.vods.associate { it.id to keyframes }): PlanResult =
        ExportPlanner.plan(project) { lists[it.id] }

    private fun ready(project: Project): ExportPlan = assertIs<PlanResult.Ready>(plan(project)).plan

    @Test
    fun `each match is cut at the keyframe inside its stored millisecond`() {
        val project = Project(name = "p", vods = listOf(vod("a", 3600)), matches = listOf(match("a", 4_021, 10_021)))
        val segment = ready(project).segments.single()
        assertEquals(4_021_333, segment.startMicros)
        assertEquals(10_021_333, segment.endMicros)
        assertEquals(6_000_000, segment.cutMicros)
        assertEquals("vods/a.mp4", segment.file)
        assertEquals(1, segment.number)
    }

    @Test
    fun `matches keep their order and are the ones the description lists`() {
        val project = Project(
            name = "p",
            vods = listOf(vod("a", 3600), vod("b", 3600)),
            matches = listOf(
                match("a", 100_021, 200_021),
                match("x", 0, 2_021), // VOD not picked: left out, keeps its number
                match("a", 300_021, 400_021),
                match("a", 500_021, 600_021).copy(end = VodPosition("b", 2_021)), // across two VODs: left out
                match("b", 2_021, 6_021),
            ),
        )
        val plan = ready(project)
        assertEquals(listOf(1, 3, 5), plan.segments.map { it.number })
        assertEquals(listOf("a", "a", "b"), plan.segments.map { it.vodId })
        assertEquals(DescriptionBuilder.build(project).chapters.map { it.number }, plan.segments.map { it.number })
        assertEquals(DescriptionBuilder.build(project), plan.description)
        assertEquals(204_000_000, plan.cutMicros)
    }

    @Test
    fun `a match from the start of a vod starts at its first keyframe`() {
        val project = Project(name = "p", vods = listOf(vod("a", 3600)), matches = listOf(match("a", 0, 4_021)))
        assertEquals(21_333, ready(project).segments.single().startMicros)
    }

    @Test
    fun `a match to the end of a vod runs to the end of the file`() {
        val project = Project(name = "p", vods = listOf(vod("a", 3600)), matches = listOf(match("a", 3_598_021, 3_600_000)))
        val segment = ready(project).segments.single()
        assertEquals(null, segment.endMicros)
        assertEquals(3_600_000_000 - 3_598_021_333, segment.cutMicros)
    }

    @Test
    fun `a stored point that is no keyframe is refused`() {
        val project = Project(name = "p", vods = listOf(vod("a", 3600)), matches = listOf(match("a", 4_021, 10_021), match("a", 20_022, 30_021)))
        assertEquals(PlanResult.Refused(ExportMessages.notACutPoint(2)), plan(project))
    }

    @Test
    fun `nothing to export is refused`() {
        assertEquals(PlanResult.Refused(ExportMessages.NOTHING_TO_EXPORT), plan(Project(name = "p", vods = listOf(vod("a", 3600)))))
    }

    @Test
    fun `a vod that isn't downloaded is refused`() {
        val project = Project(
            name = "p",
            vods = listOf(vod("a", 3600), vod("b", 3600).copy(download = DownloadState.PAUSED)),
            matches = listOf(match("a", 4_021, 10_021), match("b", 4_021, 10_021)),
        )
        assertEquals(PlanResult.Refused(ExportMessages.NOT_DOWNLOADED), plan(project))
    }

    @Test
    fun `an unreadable keyframe list is refused with the vod`() {
        val project = Project(name = "p", vods = listOf(vod("a", 3600), vod("b", 3600)), matches = listOf(match("b", 4_021, 10_021)))
        assertEquals(PlanResult.Refused(MarkMessages.cutPointsUnreadable(1)), plan(project, mapOf("a" to keyframes, "b" to null)))
    }

    @Test
    fun `vods with the same settings are all copied`() {
        val project = Project(name = "p", vods = listOf(vod("a", 3600), vod("b", 3600)), matches = listOf(match("a", 4_021, 10_021), match("b", 4_021, 10_021)))
        val plan = ready(project)
        assertEquals(listOf(false, false), plan.segments.map { it.reencode })
        assertEquals(emptyList(), plan.reencodedVods)
        assertEquals(hd, plan.video)
        assertEquals(stereo, plan.audio)
    }

    @Test
    fun `only the vod with the least match time is re-encoded to the other's settings`() {
        // b has more matches but less match time than a.
        val project = Project(
            name = "p",
            vods = listOf(vod("a", 3600), vod("b", 3600, sd, mono)),
            matches = listOf(match("a", 4_021, 100_021), match("b", 4_021, 10_021), match("b", 20_021, 30_021)),
        )
        val plan = ready(project)
        assertEquals(listOf(false, true, true), plan.segments.map { it.reencode })
        assertEquals(listOf("b"), plan.reencodedVods)
        assertEquals(hd, plan.video)
        assertEquals(stereo, plan.audio)
    }

    @Test
    fun `the settings used first win a tie`() {
        val project = Project(
            name = "p",
            vods = listOf(vod("a", 3600, sd, mono), vod("b", 3600)),
            matches = listOf(match("a", 4_021, 10_021), match("b", 4_021, 10_021)),
        )
        val plan = ready(project)
        assertEquals(sd, plan.video)
        assertEquals(mono, plan.audio)
        assertEquals(listOf("b"), plan.reencodedVods)
    }

    @Test
    fun `video that isn't h264 is refused`() {
        val project = Project(name = "p", vods = listOf(vod("a", 3600, hd.copy(codec = "hevc"))), matches = listOf(match("a", 4_021, 10_021)))
        assertEquals(PlanResult.Refused(ExportMessages.unsupportedVideo("hevc")), plan(project))
    }

    @Test
    fun `the same project gives the same plan`() {
        val project = Project(name = "p", vods = listOf(vod("a", 3600), vod("b", 3600, sd)), matches = listOf(match("a", 4_021, 10_021), match("b", 4_021, 10_021)))
        assertEquals(plan(project), plan(project))
    }

    @Test
    fun `the blocker says why export can't start yet`() {
        val project = Project(name = "p", vods = listOf(vod("a", 3600), vod("b", 3600).copy(download = DownloadState.DOWNLOADING)))
        assertEquals(ExportMessages.NOTHING_TO_EXPORT, ExportPlanner.blocker(project))
        assertEquals(null, ExportPlanner.blocker(project.copy(matches = listOf(match("a", 4_021, 10_021)))))
        assertEquals(ExportMessages.NOT_DOWNLOADED, ExportPlanner.blocker(project.copy(matches = listOf(match("b", 4_021, 10_021)))))
    }
}
