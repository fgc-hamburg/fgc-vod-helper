package de.fgchamburg.vodhelper.core.marking

import kotlin.test.Test
import kotlin.test.assertEquals

class CutPointsTest {
    // Keyframes that don't fall on whole milliseconds, as Twitch's 90 kHz timestamps usually don't.
    private val cuts = CutPoints(5_000, listOf(0, 2_000_500, 4_000_999))

    @Test
    fun `cut points are the start, each keyframe rounded down to the millisecond, and the end`() {
        assertEquals(listOf(0L, 2_000L, 4_000L, 5_000L), cuts.millis)
    }

    @Test
    fun `a start snaps back to the cut point at or before it`() {
        assertEquals(0, cuts.atOrBefore(1_999))
        assertEquals(2_000, cuts.atOrBefore(2_000))
        assertEquals(2_000, cuts.atOrBefore(3_999))
        assertEquals(4_000, cuts.atOrBefore(4_000))
        assertEquals(5_000, cuts.atOrBefore(5_000))
    }

    @Test
    fun `an end snaps forward to the cut point at or after it`() {
        assertEquals(0, cuts.atOrAfter(0))
        assertEquals(2_000, cuts.atOrAfter(1))
        assertEquals(4_000, cuts.atOrAfter(2_001))
        assertEquals(4_000, cuts.atOrAfter(4_000))
        assertEquals(5_000, cuts.atOrAfter(4_001))
    }

    @Test
    fun `before the first keyframe the vod's start is the cut point`() {
        val late = CutPoints(5_000, listOf(1_000_000, 3_000_000))
        assertEquals(0, late.atOrBefore(500))
        assertEquals(1_000, late.atOrAfter(500))
    }

    @Test
    fun `after the last keyframe the vod's end is the cut point`() {
        assertEquals(5_000, CutPoints(5_000, listOf(0, 2_000_000)).atOrAfter(2_500))
    }

    @Test
    fun `positions outside the vod are clamped to it`() {
        assertEquals(0, cuts.atOrBefore(-10))
        assertEquals(5_000, cuts.atOrAfter(9_000))
    }

    @Test
    fun `keyframes past the end, duplicates and unsorted input are cleaned up`() {
        assertEquals(listOf(0L, 1_000L, 3_000L), CutPoints(3_000, listOf(2_999_999_000, 1_000_000, 1_000_400, 0)).millis)
        assertEquals(listOf(0L, 3_000L), CutPoints(3_000, emptyList()).millis)
    }
}
