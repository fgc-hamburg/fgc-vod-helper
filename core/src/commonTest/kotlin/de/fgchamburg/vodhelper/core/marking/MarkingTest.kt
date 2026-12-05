package de.fgchamburg.vodhelper.core.marking

import de.fgchamburg.vodhelper.core.player.FrameRate
import de.fgchamburg.vodhelper.core.player.Timeline
import de.fgchamburg.vodhelper.core.player.TimelineVod
import de.fgchamburg.vodhelper.core.project.Match
import de.fgchamburg.vodhelper.core.project.VodPosition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class MarkingTest {
    // VOD a: 10 s, keyframes every 2 s. VOD b: 6 s, keyframes every 3 s; it starts at 10 s on the time bar.
    private val timeline = Timeline(
        listOf(
            TimelineVod("a", "vods/a.mp4", 10_000, FrameRate.DEFAULT),
            TimelineVod("b", "vods/b.mp4", 6_000, FrameRate.DEFAULT),
        ),
    )
    private val marking = Marking(
        timeline,
        listOf(CutPoints(10_000, listOf(0, 2_000_000, 4_000_000, 6_000_000, 8_000_000)), CutPoints(6_000, listOf(0, 3_000_000))),
    )
    private val empty = MarkState(emptyList())

    private fun m(vod: String, start: Long, end: Long) = Match(VodPosition(vod, start), VodPosition(vod, end))

    private fun mark(state: MarkState, start: Long, end: Long) = marking.markEnd(marking.markStart(state, start), end)

    @Test
    fun `start then end adds a snapped match`() {
        val started = marking.markStart(empty, 3_500)
        assertEquals(2_000, started.pendingStart)
        assertTrue(started.matches.isEmpty())

        val done = marking.markEnd(started, 6_500)
        assertEquals(listOf(m("a", 2_000, 8_000)), done.matches)
        assertNull(done.pendingStart)
        assertNull(done.message)
        assertEquals(listOf(emptyList<Match>()), done.undo)
    }

    @Test
    fun `start snaps back and end snaps forward, and a keyframe stays where it is`() {
        assertEquals(listOf(m("a", 4_000, 6_000)), mark(empty, 4_000, 6_000).matches)
        assertEquals(listOf(m("a", 4_000, 8_000)), mark(empty, 5_999, 6_001).matches)
        // In VOD b, on the time bar's clock: 11 s is 1 s into b, 14.5 s is 4.5 s into b.
        assertEquals(listOf(m("b", 0, 6_000)), mark(empty, 11_000, 14_500).matches)
    }

    @Test
    fun `an end exactly on a vod boundary belongs to the earlier vod`() {
        assertEquals(listOf(m("a", 8_000, 10_000)), mark(empty, 8_500, 10_000).matches)
    }

    @Test
    fun `a start exactly on a vod boundary belongs to the later vod`() {
        assertEquals(10_000, marking.markStart(empty, 10_000).pendingStart)
        assertEquals(listOf(m("b", 0, 3_000)), mark(empty, 10_000, 12_000).matches)
    }

    @Test
    fun `a start at the very end is refused`() {
        val refused = marking.markStart(empty, 16_000)
        assertEquals(MarkMessages.START_AT_END, refused.message)
        assertNull(refused.pendingStart)
    }

    @Test
    fun `end without a start is refused`() {
        val refused = marking.markEnd(empty, 5_000)
        assertEquals(MarkMessages.NO_START, refused.message)
        assertTrue(refused.matches.isEmpty())
        assertFalse(refused.canUndo)
    }

    @Test
    fun `an end at or before the start is refused`() {
        val started = marking.markStart(empty, 4_000)
        assertEquals(MarkMessages.END_BEFORE_START, marking.markEnd(started, 4_000).message)
        assertEquals(MarkMessages.END_BEFORE_START, marking.markEnd(started, 3_000).message)
        assertEquals(4_000, marking.markEnd(started, 3_000).pendingStart)
    }

    @Test
    fun `a match across two vods is refused`() {
        val refused = mark(empty, 9_000, 11_000)
        assertEquals(MarkMessages.ACROSS_VODS, refused.message)
        assertTrue(refused.matches.isEmpty())
        assertEquals(8_000, refused.pendingStart)
    }

    @Test
    fun `a start inside a match is refused, its end is fine`() {
        val one = MarkState(listOf(m("a", 2_000, 6_000)))
        val refused = marking.markStart(one, 4_000)
        assertEquals(MarkMessages.insideMatch(1), refused.message)
        assertNull(refused.pendingStart)
        assertEquals(6_000, marking.markStart(one, 6_000).pendingStart)
    }

    @Test
    fun `a start just after a match snaps back to that match's end, not into it`() {
        val one = MarkState(listOf(m("a", 2_000, 4_000)))
        assertEquals(4_000, marking.markStart(one, 5_500).pendingStart)
    }

    @Test
    fun `a match covering another is refused`() {
        val one = MarkState(listOf(m("a", 4_000, 6_000)))
        val refused = mark(one, 1_000, 7_000)
        assertEquals(MarkMessages.overlaps(1), refused.message)
        assertEquals(one.matches, refused.matches)
    }

    @Test
    fun `an end inside the next match is refused, one that snaps to its start is fine`() {
        val one = MarkState(listOf(m("a", 6_000, 8_000)))
        assertEquals(MarkMessages.overlaps(1), mark(one, 2_000, 6_500).message)
        assertEquals(m("a", 2_000, 6_000), mark(one, 2_000, 5_000).matches[0])
    }

    @Test
    fun `touching matches are fine and the list stays in time bar order`() {
        val later = mark(empty, 10_500, 12_000)
        val touching = mark(mark(later, 4_500, 5_000), 2_000, 4_000)
        assertEquals(listOf(m("a", 2_000, 4_000), m("a", 4_000, 6_000), m("b", 0, 3_000)), touching.matches)
    }

    @Test
    fun `blocks are the saved marks on the time bar`() {
        val blocks = marking.blocks(listOf(m("a", 2_000, 8_000), m("gone", 0, 1_000), m("b", 0, 3_000)))
        assertEquals(listOf(MatchBlock(0, 0, 2_000, 8_000), MatchBlock(2, 1, 10_000, 13_000)), blocks)
        assertEquals(3, blocks[1].number)
        assertEquals(3_000, blocks[1].lengthMillis)
    }

    @Test
    fun `delete removes a match and can be undone`() {
        val two = MarkState(listOf(m("a", 2_000, 4_000), m("b", 0, 3_000)))
        val deleted = marking.delete(two, 0)
        assertEquals(listOf(m("b", 0, 3_000)), deleted.matches)
        assertEquals(two.matches, marking.undo(deleted).matches)
    }

    @Test
    fun `undo goes back one change at a time`() {
        val one = mark(empty, 2_000, 4_000)
        val two = mark(one, 6_000, 8_000)
        val deleted = marking.delete(two, 0)
        val back1 = marking.undo(deleted)
        assertEquals(two.matches, back1.matches)
        val back2 = marking.undo(back1)
        assertEquals(one.matches, back2.matches)
        val back3 = marking.undo(back2)
        assertTrue(back3.matches.isEmpty())
        assertFalse(back3.canUndo)
        assertSame(back3, marking.undo(back3))
    }

    private val two = MarkState(listOf(m("a", 2_000, 4_000), m("a", 6_000, 8_000)))

    @Test
    fun `moving an edge snaps like a new mark`() {
        assertEquals(m("a", 2_000, 6_000), marking.moveEdge(two, 0, Edge.END, 5_000).matches[0])
        assertEquals(m("a", 2_000, 4_000), marking.moveEdge(two, 0, Edge.END, 2_500).matches[0])
        assertEquals(m("a", 0, 4_000), marking.moveEdge(two, 0, Edge.START, 500).matches[0])
        assertNull(marking.moveEdge(two, 0, Edge.START, 500).message)
    }

    @Test
    fun `an edge stops at the next match`() {
        val end = marking.moveEdge(two, 0, Edge.END, 7_000)
        assertEquals(m("a", 2_000, 6_000), end.matches[0])
        assertEquals(MarkMessages.edgeAtMatch(2), end.message)

        val start = marking.moveEdge(two, 1, Edge.START, 1_000)
        assertEquals(m("a", 4_000, 8_000), start.matches[1])
        assertEquals(MarkMessages.edgeAtMatch(1), start.message)
    }

    @Test
    fun `an edge stops at its vod's ends`() {
        val end = marking.moveEdge(two, 1, Edge.END, 12_000)
        assertEquals(m("a", 6_000, 10_000), end.matches[1])
        assertEquals(MarkMessages.EDGE_AT_VOD, end.message)

        val inB = MarkState(listOf(m("b", 3_000, 6_000)))
        val start = marking.moveEdge(inB, 0, Edge.START, 9_000)
        assertEquals(m("b", 0, 6_000), start.matches[0])
        assertEquals(MarkMessages.EDGE_AT_VOD, start.message)
    }

    @Test
    fun `an edge stops before the match's other edge`() {
        val start = marking.moveEdge(two, 0, Edge.START, 9_000)
        assertEquals(m("a", 2_000, 4_000), start.matches[0])
        assertEquals(MarkMessages.EDGE_AT_OTHER_EDGE, start.message)

        val end = marking.moveEdge(two, 0, Edge.END, 1_000)
        assertEquals(m("a", 2_000, 4_000), end.matches[0])
        assertEquals(MarkMessages.EDGE_AT_OTHER_EDGE, end.message)
    }

    @Test
    fun `a whole drag is one undo step`() {
        marking.moveEdge(two, 0, Edge.END, 5_000)
        val last = marking.moveEdge(two, 0, Edge.END, 5_500)
        assertEquals(two.undo.size + 1, last.undo.size)
        assertEquals(two.matches, marking.undo(last).matches)

        val unchanged = marking.moveEdge(two, 0, Edge.END, 4_000)
        assertEquals(two.matches, unchanged.matches)
        assertFalse(unchanged.canUndo)
    }

    @Test
    fun `the nearest edge within reach is picked`() {
        val touching = marking.blocks(listOf(m("a", 2_000, 4_000), m("a", 4_000, 6_000)))
        assertEquals(0 to Edge.START, marking.edgeNear(touching, 1_950, 100))
        assertEquals(0 to Edge.END, marking.edgeNear(touching, 3_950, 100))
        // Exactly where they touch: the earlier match's end. Just inside the later match: its start.
        assertEquals(0 to Edge.END, marking.edgeNear(touching, 4_000, 100))
        assertEquals(1 to Edge.START, marking.edgeNear(touching, 4_050, 100))
        assertNull(marking.edgeNear(touching, 3_000, 100))
    }
}
