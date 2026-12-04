package de.fgchamburg.vodhelper.core.vods

import de.fgchamburg.vodhelper.core.project.Vod
import kotlin.test.Test
import kotlin.test.assertEquals

class VodMessagesTest {
    @Test
    fun `lengths show hours only from an hour on`() {
        assertEquals("0:12", VodMessages.length(12_999))
        assertEquals("45:10", VodMessages.length(2_710_000))
        assertEquals("1:00:00", VodMessages.length(3_600_000))
        assertEquals("10:02:03", VodMessages.length(36_123_000))
    }

    @Test
    fun `expiry texts`() {
        assertEquals(null, VodMessages.daysLeft(null))
        assertEquals("Twitch has probably deleted it already", VodMessages.daysLeft(-1))
        assertEquals("Less than a day left on Twitch", VodMessages.daysLeft(0))
        assertEquals("About 1 day left on Twitch", VodMessages.daysLeft(1))
        assertEquals("About 53 days left on Twitch", VodMessages.daysLeft(53))
    }

    @Test
    fun `save and removal texts count correctly`() {
        assertEquals("Save selection (0 VODs)", VodMessages.save(0))
        assertEquals("Save selection (1 VOD)", VodMessages.save(1))
        assertEquals("Save selection (3 VODs)", VodMessages.save(3))
        assertEquals("\"Weekly pt 2\" has 1 match mark.", VodMessages.removeLine(VodMarks(Vod("1", "Weekly pt 2", "", 0), 1)))
        assertEquals("\"Untitled broadcast\" has 4 match marks.", VodMessages.removeLine(VodMarks(Vod("1", " ", "", 0), 4)))
    }
}
