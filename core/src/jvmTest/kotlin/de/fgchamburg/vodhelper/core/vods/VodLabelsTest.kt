package de.fgchamburg.vodhelper.core.vods

import de.fgchamburg.vodhelper.core.project.DownloadState
import de.fgchamburg.vodhelper.core.project.Vod
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals

class VodLabelsTest {
    private val berlin = VodLabels(ZoneId.of("Europe/Berlin"))
    private val start = "2026-11-14T13:00:05Z"
    private val startSeconds = 1_794_661_205L

    @Test
    fun `dates are shown in the user's time zone`() {
        assertEquals("Sat 14 Nov 2026, 14:00", berlin.date(start))
        assertEquals("Sat 4 Jul 2026, 15:00", berlin.date("2026-07-04T13:00:00Z")) // summer time
        assertEquals("Sat 14 Nov 2026, 08:00", VodLabels(ZoneId.of("America/New_York")).date(start))
    }

    @Test
    fun `an unreadable date is shown as given`() = assertEquals("soon", berlin.date("soon"))

    @Test
    fun `row has every text`() {
        val vod = Vod("1", "Weekly pt 1", start, 7_503_000, "https://t/1.jpg")
        assertEquals(
            VodRow("1", "Weekly pt 1", "Sat 14 Nov 2026, 14:00", "2:05:03", "https://t/1.jpg", "About 3 days left on Twitch", false),
            berlin.row(vod, 7, startSeconds + 4 * 86_400 - 1),
        )
    }

    @Test
    fun `two days or less is a warning, unknown is not`() {
        val vod = Vod("1", "", start, 0)
        val soon = berlin.row(vod, 7, startSeconds + 4 * 86_400 + 1)
        assertEquals("About 2 days left on Twitch", soon.expiry)
        assertEquals(true, soon.expiresSoon)
        assertEquals("Untitled broadcast", soon.title)

        val unknown = berlin.row(vod.copy(broadcastStart = ""), 7, startSeconds)
        assertEquals(null, unknown.expiry)
        assertEquals(false, unknown.expiresSoon)
    }

    @Test
    fun `a vod twitch no longer lists says so`() =
        assertEquals("No longer on Twitch", berlin.row(Vod("1", "t", start, 0), 7, startSeconds, onTwitch = false).note)

    @Test
    fun `a downloaded vod shows no days left on twitch`() {
        val vod = Vod("1", "t", start, 0, download = DownloadState.DONE)
        val row = berlin.row(vod, 7, startSeconds + 6 * 86_400)
        assertEquals(null, row.expiry)
        assertEquals(false, row.expiresSoon)
        // Not downloaded yet: the same VOD still warns.
        assertEquals(true, berlin.row(vod.copy(download = DownloadState.NOT_STARTED), 7, startSeconds + 6 * 86_400).expiresSoon)
    }
}
