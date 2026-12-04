package de.fgchamburg.vodhelper.core.vods

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class VodExpiryTest {
    // 2026-11-14T13:00:05Z
    private val start = "2026-11-14T13:00:05Z"
    private val startSeconds = 1_794_661_205L
    private val day = 86_400L

    @Test
    fun `reads the broadcast start`() = assertEquals(startSeconds, VodExpiry.startEpochSeconds(start))

    @Test
    fun `right after the broadcast all retention days are left`() =
        assertEquals(7, VodExpiry.daysLeft(start, 7, startSeconds))

    @Test
    fun `days left round down`() {
        assertEquals(6, VodExpiry.daysLeft(start, 7, startSeconds + 1))
        assertEquals(1, VodExpiry.daysLeft(start, 7, startSeconds + 6 * day))
        assertEquals(0, VodExpiry.daysLeft(start, 7, startSeconds + 6 * day + 1))
    }

    @Test
    fun `retention changes the estimate`() {
        assertEquals(53, VodExpiry.daysLeft(start, 60, startSeconds + 6 * day + 1))
        assertEquals(7, VodExpiry.daysLeft(start, 14, startSeconds + 6 * day + 1))
    }

    @Test
    fun `at the deadline none are left and past it the count is negative`() {
        assertEquals(0, VodExpiry.daysLeft(start, 7, startSeconds + 7 * day - 1))
        assertEquals(0, VodExpiry.daysLeft(start, 7, startSeconds + 7 * day))
        assertEquals(-1, VodExpiry.daysLeft(start, 7, startSeconds + 7 * day + 1))
    }

    @Test
    fun `an unreadable start is unknown`() {
        assertNull(VodExpiry.daysLeft("", 7, startSeconds))
        assertNull(VodExpiry.daysLeft("yesterday", 7, startSeconds))
    }
}
