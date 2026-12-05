package de.fgchamburg.vodhelper.core.vods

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

class VodSelectionTest {
    private val part1 = Vod("300", "Weekly pt 1", "2026-11-14T09:00:00Z", 3_600_000, "https://t/300.jpg")
    private val part2 = Vod("100", "Weekly pt 2", "2026-11-14T13:00:05Z", 7_200_000, "https://t/100.jpg")
    private val part3 = Vod("200", "Weekly pt 3", "2026-11-14T13:00:05.5Z", 1_000_000, "https://t/200.jpg")

    private fun match(vodId: String, from: Long) = Match(VodPosition(vodId, from), VodPosition(vodId, from + 60_000))

    @Test
    fun `picked vods are ordered by broadcast start, not by pick order or id`() {
        // Compared as times: as text, "…05.5Z" would sort before "…05Z".
        val saved = VodSelection.save(Project(name = "p"), listOf(part3, part2, part1))
        assertEquals(listOf("300", "100", "200"), saved.vods.map { it.id })
    }

    @Test
    fun `same start orders by id`() {
        val twin = part2.copy(id = "099")
        assertEquals(listOf("099", "100"), VodSelection.ordered(listOf(part2, twin)).map { it.id })
    }

    @Test
    fun `save keeps download state and refreshes details from twitch`() {
        val downloaded = part2.copy(title = "old title", lengthMillis = 5, localFile = "vods/100.mp4", download = DownloadState.DONE)
        val project = Project(name = "p", vods = listOf(downloaded))

        val saved = VodSelection.save(project, listOf(part2, part1))

        assertEquals(
            // The title is fresh from Twitch; the length stays the downloaded file's.
            listOf(part1, part2.copy(lengthMillis = 5, localFile = "vods/100.mp4", download = DownloadState.DONE)),
            saved.vods,
        )
    }

    @Test
    fun `save keeps a downloaded vod's length and media`() {
        val media = MediaInfo(3_000, VideoSettings("h264", 1920, 1080, "60/1", "yuv420p"), AudioSettings("aac", 48000, 2))
        val done = part2.copy(lengthMillis = 3_000, localFile = "vods/100.mp4", download = DownloadState.DONE, media = media)
        val notStarted = part1.copy(lengthMillis = 1_000)
        val project = Project(name = "p", vods = listOf(notStarted, done))

        val saved = VodSelection.save(project, listOf(part1.copy(lengthMillis = 2_000), part2.copy(lengthMillis = 9_000)))

        assertEquals(
            listOf(
                part1.copy(lengthMillis = 2_000),
                part2.copy(lengthMillis = 3_000, localFile = "vods/100.mp4", download = DownloadState.DONE, media = media),
            ),
            saved.vods,
        )
    }

    @Test
    fun `marks are counted on their vod`() {
        val project = Project(
            name = "p",
            vods = listOf(part1, part2),
            matches = listOf(match("100", 0), match("300", 0), match("100", 90_000)),
        )
        assertEquals(2, VodSelection.marksOn(project, "100"))
        assertEquals(1, VodSelection.marksOn(project, "300"))
        assertEquals(0, VodSelection.marksOn(project, "200"))
    }

    @Test
    fun `removals with marks lists only removed vods that have marks, in project order`() {
        val project = Project(
            name = "p",
            vods = listOf(part1, part2, part3),
            matches = listOf(match("200", 0), match("100", 0), match("200", 90_000)),
        )

        val removals = VodSelection.removalsWithMarks(project, pickedIds = setOf("100"))

        assertEquals(listOf(VodMarks(part3, 2)), removals)
        assertEquals(emptyList(), VodSelection.removalsWithMarks(project, setOf("100", "200", "300")))
    }

    @Test
    fun `a match ending on a removed vod counts as a mark on it`() {
        val crossing = Match(VodPosition("300", 0), VodPosition("100", 1_000))
        val project = Project(name = "p", vods = listOf(part1, part2), matches = listOf(crossing))
        assertEquals(listOf(VodMarks(part2, 1)), VodSelection.removalsWithMarks(project, setOf("300")))
    }

    @Test
    fun `save drops marks on removed vods and keeps the others in order`() {
        val keepA = match("300", 0)
        val drop = match("100", 0)
        val keepB = match("300", 90_000)
        val project = Project(name = "p", vods = listOf(part1, part2), matches = listOf(keepA, drop, keepB))

        val saved = VodSelection.save(project, listOf(part1))

        assertEquals(listOf(part1), saved.vods)
        assertEquals(listOf(keepA, keepB), saved.matches)
    }
}
