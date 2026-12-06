package de.fgchamburg.vodhelper.core.player

import kotlin.test.Test
import kotlin.test.assertEquals

class PlayerMessagesTest {
    @Test
    fun `times always show hours and milliseconds`() {
        assertEquals("0:00:00.000", PlayerMessages.time(0))
        assertEquals("0:00:00.007", PlayerMessages.time(7))
        assertEquals("0:12:34.567", PlayerMessages.time(754_567))
        assertEquals("1:02:03.456", PlayerMessages.time(3_723_456))
        assertEquals("10:00:00.000", PlayerMessages.time(36_000_000))
    }

    @Test
    fun `negative times show as 0`() {
        assertEquals("0:00:00.000", PlayerMessages.time(-1))
    }

    @Test
    fun `overall time with the total`() {
        assertEquals("0:12:34.567 / 4:10:00.000", PlayerMessages.overall(754_567, 15_000_000))
    }

    @Test
    fun `vod time counts vods from 1`() {
        assertEquals("VOD 2, 0:12:34.567", PlayerMessages.vodTime(TimelinePoint(1, 754_567)))
        assertEquals("VOD 1", PlayerMessages.vodLabel(0))
        assertEquals("VOD 3", PlayerMessages.vodLabel(2))
    }

    @Test
    fun `unavailable gives the reason`() {
        assertEquals("The video player can't start: libvlc not found", PlayerMessages.unavailable("libvlc not found"))
    }
}
